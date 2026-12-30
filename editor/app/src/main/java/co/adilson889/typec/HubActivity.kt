package co.adilson889.typec

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Ecrã inicial: gestão de projetos e de plugins. */
class HubActivity : Activity() {

    private val fundo = Color.parseColor("#0D1117")
    private val cartao = Color.parseColor("#161B22")
    private val borda = Color.parseColor("#30363D")
    private val texto = Color.parseColor("#C9D1D9")
    private val apagado = Color.parseColor("#8B949E")
    private val verde = Color.parseColor("#3FB950")
    private val pedidoApk = 41

    private lateinit var conteudo: LinearLayout
    private lateinit var abas: List<TextView>
    private var aba = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun raiz() = File(getExternalFilesDir(null), "typec").apply { mkdirs() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = fundo
        window.navigationBarColor = fundo

        val tela = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(fundo)
            fitsSystemWindows = true
        }
        tela.addView(rotulo("PortugolTipado", 22f, texto).apply { setPadding(dp(16), dp(16), dp(16), dp(8)) })

        val barra = LinearLayout(this)
        abas = listOf("Projetos", "Plugins").mapIndexed { i, nome ->
            rotulo(nome, 15f, texto).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { aba = i; mostrar() }
                barra.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        tela.addView(barra)

        conteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(24))
        }
        tela.addView(ScrollView(this).apply { addView(conteudo) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(tela)
    }

    override fun onResume() {
        super.onResume()
        mostrar()
    }

    private fun mostrar() {
        abas.forEachIndexed { i, t -> t.setTextColor(if (i == aba) verde else apagado) }
        conteudo.removeAllViews()
        if (aba == 0) projetos() else plugins()
    }

    private fun projetos() {
        botao("Novo projeto") { novoProjeto() }
        item("Todos os ficheiros", "Abre a pasta completa") { abrir(null) }
        raiz().listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedByDescending { it.lastModified() }
            ?.forEach { pasta ->
                val quantos = pasta.walkTopDown().count { it.isFile }
                item(pasta.name, "$quantos ficheiro(s). Toca para abrir, mantém para apagar", { apagar(pasta) }) {
                    abrir(pasta.name)
                }
            }
    }

    private fun abrir(projeto: String?) {
        startActivity(Intent(this, MainActivity::class.java).putExtra("projeto", projeto))
    }

    private fun novoProjeto() {
        val campo = EditText(this).apply { hint = "Nome do projeto"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("Novo projeto").setView(campo)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Criar") { _, _ ->
                val nome = campo.text.toString().trim()
                val pasta = File(raiz(), nome)
                if (nome.isEmpty() || nome.startsWith(".") || '/' in nome || pasta.exists() || !pasta.mkdirs()) {
                    Toast.makeText(this, "Nome inválido ou já usado", Toast.LENGTH_SHORT).show()
                } else {
                    File(pasta, "main.port").writeText("funcao inicio() {\n    escreva(\"Olá\\n\")\n}\n")
                    abrir(nome)
                }
            }.show()
    }

    private fun apagar(pasta: File) {
        AlertDialog.Builder(this).setTitle("Apagar ${pasta.name}?")
            .setMessage("Todos os ficheiros do projeto são apagados. Não dá para recuperar.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Apagar") { _, _ ->
                pasta.deleteRecursively()
                getSharedPreferences("sessao:${pasta.name}", MODE_PRIVATE).edit().clear().apply()
                mostrar()
            }.show()
    }

    private fun plugins() {
        val compilador = CompiladorNativo(this).disponivel()
        item(
            "Compilador C (NDK)",
            if (compilador) "Instalado. Os programas correm como código nativo."
            else "Não instalado. No CodeAssist, abre Plugins e instala o NDK."
        ) {}
        botao("Instalar plugin a partir de um APK") {
            val pedido = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/vnd.android.package-archive")
            startActivityForResult(pedido, pedidoApk)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val apk = data?.data ?: return
        if (requestCode != pedidoApk || resultCode != RESULT_OK) return
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(apk, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { Toast.makeText(this, "Não foi possível abrir o instalador", Toast.LENGTH_LONG).show() }
    }

    private fun rotulo(valor: String, tamanho: Float, cor: Int) = TextView(this).apply {
        text = valor
        textSize = tamanho
        setTextColor(cor)
    }

    private fun caixa() = GradientDrawable().apply {
        setColor(cartao)
        setStroke(dp(1), borda)
        cornerRadius = dp(8).toFloat()
    }

    private fun adicionar(vista: View) {
        conteudo.addView(vista, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
    }

    private fun botao(nome: String, acao: () -> Unit) {
        adicionar(rotulo(nome, 15f, verde).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = caixa()
            setOnClickListener { acao() }
        })
    }

    private fun item(titulo: String, detalhe: String, longo: (() -> Unit)? = null, acao: () -> Unit) {
        adicionar(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = caixa()
            addView(rotulo(titulo, 16f, texto))
            addView(rotulo(detalhe, 12f, apagado))
            setOnClickListener { acao() }
            if (longo != null) setOnLongClickListener { longo(); true }
        })
    }
}
