package co.adilson889.typec

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import co.adilson889.typec.diagnostico.Diagnostico

/**
 * Painel da compilação nativa: estado, saída do programa, mensagens do
 * compilador e problemas. Ao lado em paisagem, em baixo em retrato.
 */
class PainelCompilacao(
    private val contexto: Context,
    private val aoEscolher: (Diagnostico) -> Unit
) : Dialog(contexto, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar) {

    enum class Estado(val texto: String, val cor: String) {
        COMPILAR("A compilar", "#8AB4F8"),
        EXECUTAR("A executar", "#8AB4F8"),
        CONCLUIDO("Concluído", "#4CAF50"),
        ERRO("Erro", "#E57373")
    }

    private enum class Aba(val titulo: String) { SAIDA("Saída"), LOG("Log"), PROBLEMAS("Problemas") }

    var ocupado = false
        private set

    private var saida = ""
    private var log = ""
    private var problemas: List<Diagnostico> = emptyList()
    private var aba = Aba.SAIDA

    private val etiquetaEstado = TextView(contexto)
    private val abas = HashMap<Aba, TextView>()
    private val filtro = EditText(contexto)
    private val lista = LinearLayout(contexto).apply { orientation = LinearLayout.VERTICAL }

    private fun dp(v: Int) = contexto.dpPx(v)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val raiz = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#252526"))
        }

        val topo = linha()
        etiquetaEstado.textSize = 13f
        etiquetaEstado.setTypeface(null, Typeface.BOLD)
        topo.addView(etiquetaEstado, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topo.addView(botao("Copiar") { copiar() })
        topo.addView(botao("Fechar") { dismiss() })
        raiz.addView(topo)

        val barra = linha()
        Aba.values().forEach { a ->
            val t = botao(a.titulo) { aba = a; desenhar() }
            abas[a] = t
            barra.addView(t)
        }
        raiz.addView(barra)

        filtro.apply {
            hint = "Filtrar..."
            textSize = 13f
            setSingleLine()
            setTextColor(Color.parseColor("#E6E6E6"))
            setHintTextColor(Color.parseColor("#9A9A9A"))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = desenhar()
            })
        }
        raiz.addView(filtro)

        val rolagem = ScrollView(contexto).apply {
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            addView(lista)
        }
        raiz.addView(rolagem, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(raiz)
        setCanceledOnTouchOutside(false)
    }

    private fun linha() = LinearLayout(contexto).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(2), dp(8), dp(2))
    }

    private fun botao(texto: String, acao: () -> Unit) = TextView(contexto).apply {
        text = texto
        textSize = 13f
        setTextColor(Color.parseColor("#E6E6E6"))
        setPadding(dp(10), dp(8), dp(10), dp(8))
        setOnClickListener { acao() }
    }

    fun abrir() {
        show()
        val paisagem = contexto.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val ecra = contexto.resources.displayMetrics
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
            if (paisagem) {
                setLayout((ecra.widthPixels * 0.42f).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
                setGravity(Gravity.END)
            } else {
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (ecra.heightPixels * 0.5f).toInt())
                setGravity(Gravity.BOTTOM)
            }
        }
    }

    fun iniciar() {
        ocupado = true
        saida = ""
        log = ""
        problemas = emptyList()
        aba = Aba.SAIDA
        filtro.setText("")
        estado(Estado.COMPILAR)
        abrir()
    }

    /** Erros do próprio PortugolTipado: não chega a haver C para compilar. */
    fun falharAntesDeCompilar(lista: List<Diagnostico>, mensagem: String) {
        iniciar()
        problemas = lista
        log = mensagem
        aba = if (lista.isEmpty()) Aba.LOG else Aba.PROBLEMAS
        ocupado = false
        estado(Estado.ERRO)
    }

    fun compilado(ok: Boolean, mensagens: String, avisos: List<Diagnostico>) {
        log = mensagens.ifBlank { "Compilado sem mensagens." }
        problemas = avisos
        if (!ok) aba = Aba.LOG
        estado(if (ok) Estado.EXECUTAR else Estado.ERRO)
    }

    fun atualizarSaida(texto: String) {
        saida = semCores(texto)
        if (aba == Aba.SAIDA) desenhar()
    }

    fun terminar(texto: String) {
        ocupado = false
        saida = semCores(texto)
        val falhou = etiquetaEstado.text == Estado.ERRO.texto ||
            texto.startsWith("A compilação falhou") || texto.startsWith("Erro ao compilar") ||
            texto.contains("O programa terminou com o código")
        estado(if (falhou) Estado.ERRO else Estado.CONCLUIDO)
    }

    private fun semCores(texto: String) = texto.replace(Regex("\u001B\\[[0-9;]*[A-Za-z]"), "")

    private fun estado(e: Estado) {
        etiquetaEstado.text = e.texto
        etiquetaEstado.setTextColor(Color.parseColor(e.cor))
        desenhar()
    }

    private fun visiveis(): List<String> {
        val procura = filtro.text.toString()
        val linhas = when (aba) {
            Aba.SAIDA -> saida.lines()
            Aba.LOG -> log.lines()
            Aba.PROBLEMAS -> problemas.map { "linha ${it.linha}: ${it.mensagem}" }
        }
        return linhas.filter { it.contains(procura, ignoreCase = true) }
    }

    private fun desenhar() {
        abas.forEach { (a, t) ->
            t.setTypeface(null, if (a == aba) Typeface.BOLD else Typeface.NORMAL)
            t.background = if (a != aba) null else GradientDrawable().apply {
                setColor(Color.parseColor("#3C3C3C"))
                cornerRadius = dp(8).toFloat()
            }
        }
        abas[Aba.PROBLEMAS]?.text = if (problemas.isEmpty()) "Problemas" else "Problemas (${problemas.size})"
        lista.removeAllViews()
        if (aba == Aba.PROBLEMAS) {
            val procura = filtro.text.toString()
            problemas.filter { it.mensagem.contains(procura, ignoreCase = true) }.forEach { d ->
                lista.addView(texto("linha ${d.linha}: ${d.mensagem}", corDe(d.gravidade)).apply {
                    setOnClickListener { dismiss(); aoEscolher(d) }
                })
            }
        } else {
            lista.addView(texto(visiveis().joinToString("\n"), Color.parseColor("#E6E6E6")).apply {
                setTextIsSelectable(true)
            })
        }
    }

    private fun texto(conteudo: String, cor: Int) = TextView(contexto).apply {
        text = conteudo
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setTextColor(cor)
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }

    private fun copiar() {
        val area = contexto.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        area.setPrimaryClip(ClipData.newPlainText(aba.titulo, visiveis().joinToString("\n")))
        Toast.makeText(contexto, "Copiado", Toast.LENGTH_SHORT).show()
    }
}
