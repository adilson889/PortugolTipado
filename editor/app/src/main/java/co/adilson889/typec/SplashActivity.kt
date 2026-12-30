@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package co.adilson889.typec

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject

/**
 * Tela de abertura: o logo (drawable ic_port) grande, centrado, sobre o mesmo
 * fundo do icone. Depois de um instante abre a MainActivity.
 *
 * Ao mesmo tempo, verifica em segundo plano se ha uma versao nova. O logo
 * espera no minimo 1800ms (animacao) e no maximo 5000ms (timeout). Se a
 * verificacao demorar mais que a animacao, aparece um spinner pequeno.
 *
 * Se houver versao nova, mostra um aviso com o estilo do app (Dialog com
 * WebView sobre assets/editor/aviso_atualizacao.html) antes de abrir a
 * MainActivity. O aviso so aparece uma vez.
 *
 * Toque na tela pula o splash e cancela a verificacao (se nao houver versao
 * nova pendente).
 */
class SplashActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var saindo = false
    private var jaFinalizou = false
    private var verificacaoTerminou = false
    private var tempoMinimoTerminou = false
    private var tempoMaximoAtingido = false
    private var versaoRemota: VersaoRemota? = null

    private lateinit var spinner: ProgressBar

    companion object {
        private const val TEMPO_MINIMO = 1800L
        private const val TEMPO_MAXIMO = 5000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Agenda a verificacao periodica de atualizacoes em segundo plano
        AgendadorAtualizacao.agendar(this)

        val corFundo = Color.parseColor("#010D36")
        window.statusBarColor = corFundo
        window.navigationBarColor = corFundo

        val opcoes = BitmapFactory.Options().apply { inScaled = false }
        val idLogo = resources.getIdentifier("ic_port", "drawable", packageName)
        val bitmap = BitmapFactory.decodeResource(resources, idLogo, opcoes)

        val metricas = resources.displayMetrics
        val lado = minOf(metricas.widthPixels, metricas.heightPixels)

        val logo = ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
        }

        spinner = ProgressBar(this).apply {
            visibility = View.INVISIBLE
        }

        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(logo, FrameLayout.LayoutParams(lado, lado))
            addView(spinner, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = -80
            })
        }

        val raiz = FrameLayout(this).apply {
            setBackgroundColor(corFundo)
            addView(coluna, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            ))
            setOnClickListener { pularSplash() }
        }
        setContentView(raiz)

        logo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(600)
            .start()

        handler.postDelayed({
            tempoMinimoTerminou = true
            talvezAvancar()
        }, TEMPO_MINIMO)

        handler.postDelayed({
            tempoMaximoAtingido = true
            talvezAvancar()
        }, TEMPO_MAXIMO)

        verificarAtualizacao()
    }

    // ------------------------------------------------------------
    // Verificacao de atualizacao (em paralelo com o logo)
    // ------------------------------------------------------------

    private fun temInternet(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val rede = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(rede) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            false
        }
    }

    private fun verificarAtualizacao() {
        if (!temInternet()) {
            verificacaoTerminou = true
            talvezAvancar()
            return
        }

        Thread {
            val versao = try {
                Atualizacao.lerVersaoRemota()
            } catch (e: Exception) {
                null
            }

            val instalado = codigoInstalado()

            runOnUiThread {
                if (saindo) return@runOnUiThread
                if (versao != null && versao.maisNovaQue(instalado)) {
                    versaoRemota = versao
                    NotificationManagerCompat.from(this).cancel(AtualizacaoWorker.NOTIFICACAO)
                }
                verificacaoTerminou = true
                talvezAvancar()
            }
        }.start()
    }

    private fun codigoInstalado(): Int {
        return try {
            val p = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                p.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                p.versionCode
            }
        } catch (e: Exception) { 0 }
    }

    // ------------------------------------------------------------
    // Decide quando sair do splash
    // ------------------------------------------------------------

    private fun talvezAvancar() {
        if (saindo || jaFinalizou) return

        if (tempoMaximoAtingido) {
            finalizar()
            return
        }

        if (!verificacaoTerminou) {
            if (tempoMinimoTerminou) {
                spinner.visibility = View.VISIBLE
            }
            return
        }

        if (!tempoMinimoTerminou) return

        finalizar()
    }

    private fun finalizar() {
        if (jaFinalizou) return
        jaFinalizou = true

        val versao = versaoRemota
        if (versao != null) {
            mostrarAviso(versao)
        } else {
            abrirApp()
        }
    }

    // ------------------------------------------------------------
    // Aviso de versao nova (Dialog com WebView, estilo do app)
    // ------------------------------------------------------------

    private fun mostrarAviso(versao: VersaoRemota) {
        val obrigatoria = versao.obrigatoria(codigoInstalado())

        val dialogo = Dialog(this).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setCancelable(false)
        }

        val web = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            addJavascriptInterface(PonteAviso(dialogo, versao, obrigatoria), "AtualizadorAviso")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    val dados = JSONObject()
                        .put("versionName", versao.versionName)
                        .put("obrigatoria", obrigatoria)
                    view?.evaluateJavascript(
                        "definirDados(" + JSONObject.quote(dados.toString()) + ")",
                        null
                    )
                }
            }
            loadUrl("file:///android_asset/editor/aviso_atualizacao.html")
        }

        dialogo.setContentView(web)
        dialogo.show()

        val larguraTela = resources.displayMetrics.widthPixels
        dialogo.window?.setLayout(
            (larguraTela * 0.9).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private inner class PonteAviso(
        private val dialogo: Dialog,
        private val versao: VersaoRemota,
        private val obrigatoria: Boolean
    ) {
        @JavascriptInterface
        fun acao(nome: String, json: String) {
            runOnUiThread {
                when (nome) {
                    "instalar" -> {
                        dialogo.dismiss()
                        abrirAtualizador(versao, obrigatoria)
                    }
                    "mais_tarde" -> {
                        dialogo.dismiss()
                        abrirApp()
                    }
                }
            }
        }
    }

    private fun abrirAtualizador(versao: VersaoRemota, obrigatoria: Boolean) {
        val intent = Intent(this, AtualizadorActivity::class.java).apply {
            putExtra(AtualizadorActivity.EXTRA_VERSION_CODE, versao.versionCode)
            putExtra(AtualizadorActivity.EXTRA_VERSION_NAME, versao.versionName)
            putExtra(AtualizadorActivity.EXTRA_APK, versao.apk)
            putExtra(AtualizadorActivity.EXTRA_SHA256, versao.sha256)
            putExtra(AtualizadorActivity.EXTRA_TAMANHO, versao.tamanho)
            putExtra(AtualizadorActivity.EXTRA_CHANGELOG, versao.changelog)
            putExtra(AtualizadorActivity.EXTRA_OBRIGATORIA, obrigatoria)
        }
        startActivity(intent)
        finish()
    }

    // ------------------------------------------------------------
    // Toque na tela pula o splash
    // ------------------------------------------------------------

    private fun pularSplash() {
        if (saindo || jaFinalizou) return
        if (versaoRemota != null) return
        abrirApp()
    }

    private fun abrirApp() {
        if (saindo) return
        saindo = true
        startActivity(Intent(this, MainActivity::class.java))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}