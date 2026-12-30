@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package co.adilson889.typec

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File
import org.json.JSONObject

/**
 * Ecrã de atualizacao. Segue o estilo das outras telas: WebView sobre
 * assets/editor/atualizar.html, com uma ponte JavaScript para o codigo nativo.
 *
 * Recebe os dados da versao nova (por Intent, vindo da notificacao ou da
 * verificacao ao abrir) e:
 *   - carrega o HTML do changelog para dentro do WebView;
 *   - expoe acoes para o HTML pedir o download e a instalacao.
 *
 * O botao "INSTALAR ATUALIZACAO" fica dentro do HTML, como nas outras telas
 * (mesmo estilo). O download e a instalacao reais ficam aqui, no lado nativo.
 */
class AtualizadorActivity : Activity() {

    companion object {
        const val EXTRA_VERSION_CODE = "versionCode"
        const val EXTRA_VERSION_NAME = "versionName"
        const val EXTRA_APK = "apk"
        const val EXTRA_SHA256 = "sha256"
        const val EXTRA_TAMANHO = "tamanho"
        const val EXTRA_CHANGELOG = "changelog"
        const val EXTRA_OBRIGATORIA = "obrigatoria"

        private const val PEDIDO_PERMISSAO = 7
    }

    private lateinit var web: WebView
    private val corFundo = Color.parseColor("#1E1E1E")

    private var versionCode = 0
    private var versionName = ""
    private var apkUrl = ""
    private var sha256 = ""
    private var tamanho = 0L
    private var changelog = ""
    private var obrigatoria = false

    private var apkBaixado: File? = null
    private var aDescarregar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lerExtras(intent)
        web = criarWeb()
        val raiz = android.widget.FrameLayout(this)
        raiz.setBackgroundColor(corFundo)
        raiz.addView(web)
        setContentView(raiz)
        bordaABorda(window, raiz)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lerExtras(intent)
    }

    private fun lerExtras(intent: Intent) {
        versionCode = intent.getIntExtra(EXTRA_VERSION_CODE, 0)
        versionName = intent.getStringExtra(EXTRA_VERSION_NAME).orEmpty()
        apkUrl = intent.getStringExtra(EXTRA_APK).orEmpty()
        sha256 = intent.getStringExtra(EXTRA_SHA256).orEmpty()
        tamanho = intent.getLongExtra(EXTRA_TAMANHO, 0L)
        changelog = intent.getStringExtra(EXTRA_CHANGELOG).orEmpty()
        obrigatoria = intent.getBooleanExtra(EXTRA_OBRIGATORIA, false)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun criarWeb(): WebView {
        return WebView(this).apply {
            setBackgroundColor(corFundo)
            settings.javaScriptEnabled = true
            addJavascriptInterface(Ponte(), "Atualizador")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    enviarEstado()
                }
            }
            loadUrl("file:///android_asset/editor/atualizar.html")
        }
    }

    private fun js(codigo: String) {
        if (isFinishing || isDestroyed) return
        web.evaluateJavascript(codigo, null)
    }

    // ---- Estado inicial ----

    private fun enviarEstado() {
        val estado = JSONObject()
            .put("versionName", versionName)
            .put("versionCode", versionCode)
            .put("obrigatoria", obrigatoria)
        js("definirEstado(" + JSONObject.quote(estado.toString()) + ")")
        carregarChangelog()
    }

    /** Carrega o HTML do changelog (do versao.json) para dentro do WebView. */
    private fun carregarChangelog() {
        if (changelog.isBlank()) {
            js("definirChangelog(" + JSONObject.quote("") + "," + JSONObject.quote("Sem notas para esta versão.") + ")")
            return
        }
        Thread {
            val html = try {
                val ligacao = java.net.URL(
                    "https://raw.githubusercontent.com/adilson889/PortugolTipado/main/" + changelog
                ).openConnection() as java.net.HttpURLConnection
                ligacao.connectTimeout = 10000
                ligacao.readTimeout = 15000
                try {
                    if (ligacao.responseCode == 200)
                        String(ligacao.inputStream.readBytes(), Charsets.UTF_8)
                    else ""
                } finally {
                    ligacao.disconnect()
                }
            } catch (e: Exception) {
                ""
            }
            runOnUiThread {
                if (html.isBlank()) {
                    js("definirChangelog(" + JSONObject.quote("") + "," + JSONObject.quote("Não foi possível carregar as notas.") + ")")
                } else {
                    js("definirChangelog(" + JSONObject.quote(html) + "," + JSONObject.quote("") + ")")
                }
            }
        }.start()
    }

    // ---- Download e instalacao ----

    private fun descarregarEInstalar() {
        if (aDescarregar) return
        if (apkUrl.isBlank()) {
            resultado(false, "Link de download ausente.")
            return
        }

        if (!Atualizacao.podeInstalar(this)) {
            // Pede a permissao de instalar de fontes desconhecidas uma vez
            Atualizacao.pedirPermissaoInstalacao(this, PEDIDO_PERMISSAO)
            return
        }

        aDescarregar = true
        js("definirProgresso(0)")

        Thread {
            try {
                val versao = VersaoRemota(
                    versionCode = versionCode,
                    versionName = versionName,
                    minimo = 0,
                    apk = apkUrl,
                    sha256 = sha256,
                    tamanho = tamanho,
                    changelog = changelog
                )
                val ficheiro = Atualizacao.baixarApk(applicationContext, versao) { lidos, total ->
                    if (total > 0) {
                        val pct = (lidos * 100 / total).toInt().coerceIn(0, 100)
                        runOnUiThread { js("definirProgresso($pct)") }
                    }
                }
                if (!Atualizacao.verificarHash(ficheiro, sha256)) {
                    ficheiro.delete()
                    runOnUiThread {
                        aDescarregar = false
                        resultado(false, "O ficheiro descarregado não é válido. Tenta de novo.")
                    }
                    return@Thread
                }
                apkBaixado = ficheiro
                runOnUiThread {
                    aDescarregar = false
                    js("definirPronto()")
                    Atualizacao.instalar(this, ficheiro)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    aDescarregar = false
                    resultado(false, "Falhou o download. Verifica a ligação.")
                }
            }
        }.start()
    }

    private fun resultado(ok: Boolean, mensagem: String) {
        js("definirResultado(" + ok + "," + JSONObject.quote(mensagem) + ")")
    }

    // ---- Ponte JS ----

    private fun tratarAcao(nome: String, arg: JSONObject) {
        when (nome) {
            "fechar" -> finish()
            "instalar" -> descarregarEInstalar()
            "abrirLoja" -> abrirNaLoja()
        }
    }

    private fun abrirNaLoja() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
            } catch (e2: Exception) { }
        }
    }

    inner class Ponte {
        @JavascriptInterface
        fun acao(nome: String, json: String) {
            val arg = try { JSONObject(json) } catch (e: Exception) { JSONObject() }
            runOnUiThread { tratarAcao(nome, arg) }
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (obrigatoria) {
            // Nao deixa sair sem instalar: volta para o aviso
            resultado(false, "Esta atualização é obrigatória para continuar.")
            return
        }
        web.evaluateJavascript("window.voltarNoAtualizador && window.voltarNoAtualizador()") { r ->
            if (r != "true") finish()
        }
    }
}