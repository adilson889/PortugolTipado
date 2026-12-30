@file:Suppress("DEPRECATION")

package co.adilson889.typec.terminal

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import co.adilson889.typec.interpretador.FonteEntrada
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Janela do Preview: mostra o que o programa produz ao correr.
 *
 * Implementa FonteEntrada, para o comando leia() do programa pausar a
 * execucao e esperar o valor digitado. Tem o aspeto do painel de terminal
 * do modo desktop: barra com seta de voltar, titulo e copiar.
 */
class JanelaFlutuante(context: Context) : Dialog(context, android.R.style.Theme_Translucent_NoTitleBar), FonteEntrada {

    private lateinit var terminalView: JanelaTerminalView
    private lateinit var scrollVertical: ScrollView
    private lateinit var containerJanela: FrameLayout
    private lateinit var layoutParamsJanela: FrameLayout.LayoutParams
    private lateinit var linhaEntrada: LinearLayout
    private lateinit var campoEntrada: EditText
    private lateinit var areaLayout: FrameLayout

    /** Chamado quando a janela fecha: a layoutnativos liberta o renderize que estiver à espera. */
    var aoFecharJanela: (() -> Unit)? = null

    private var continuacaoPendente: Continuation<String>? = null
    private var ultimaSaida = ""

    private val corBarra = Color.parseColor("#2D2D30")
    private val corTerminal = Color.parseColor("#1E1E1E")
    private val corBorda = Color.parseColor("#3C3C3C")
    private val corTexto = Color.parseColor("#E6EDF3")
    private val corApagado = Color.parseColor("#8B8B93")
    private val corAzul = Color.parseColor("#8AB4F8")
    private val corToque = Color.parseColor("#12324F")

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawable(ColorDrawable(corBarra))
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window?.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        setCancelable(true)
        construirLayout(context)

        // Ao fechar por qualquer caminho, libera um leia() que esteja à espera,
        // para o Interpretador não ficar suspenso para sempre.
        setOnDismissListener {
            liberarEntradaPendente("")
            aoFecharJanela?.invoke()
        }
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    // Ecra inteiro, como o resto do app
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val janela = window ?: return
        val barras = WindowCompat.getInsetsController(janela, janela.decorView)
        barras.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        barras.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun fundoToque() = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply {
            setColor(corToque)
            cornerRadius = dp(6).toFloat()
        })
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
    }

    private fun linhaHorizontal() = View(context).apply { setBackgroundColor(corBorda) }

    private fun construirLayout(context: Context) {
        val raiz = FrameLayout(context)

        containerJanela = FrameLayout(context).apply {
            setBackgroundColor(corTerminal)
        }

        val colunaJanela = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // ---- Barra: seta de voltar, separador "TERMINAL" e copiar ----
        val cabecalho = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(corBarra)
            setPadding(dp(6), 0, dp(8), 0)
        }
        cabecalho.addView(BotaoVoltar(context).apply {
            contentDescription = "Voltar"
            isClickable = true
            background = fundoToque()
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(dp(44), dp(36)))

        val separador = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        separador.addView(TextView(context).apply {
            text = "TERMINAL"
            textSize = 12f
            letterSpacing = 0.08f
            setTextColor(corTexto)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0, 1f))
        separador.addView(View(context).apply { setBackgroundColor(corAzul) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2)))
        cabecalho.addView(separador, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT).apply {
            leftMargin = dp(8)
        })

        cabecalho.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        cabecalho.addView(TextView(context).apply {
            text = "Copiar"
            textSize = 13f
            setTextColor(corTexto)
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(12), 0)
            isClickable = true
            background = fundoToque()
            setOnClickListener { copiarSaida() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)))

        colunaJanela.addView(cabecalho, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)))
        colunaJanela.addView(linhaHorizontal(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))

        // ---- Corpo alternativo: View nativas (biblioteca layoutnativos), escondido até serem precisas ----
        // Fica preto: os programas do utilizador contam com este fundo
        areaLayout = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        colunaJanela.addView(areaLayout, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- Corpo: terminal ----
        terminalView = JanelaTerminalView(context).apply {
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val scrollV = ScrollView(context).apply {
            setBackgroundColor(corTerminal)
            isFillViewport = true
            addView(terminalView)
        }
        scrollVertical = scrollV
        scrollV.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if ((bottom - top) < (oldBottom - oldTop)) rolarParaFim()
        }

        colunaJanela.addView(scrollV, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- Rodape: campo de texto (escondido ate um leia() pedir).
        //      Enter do teclado confirma (IME_ACTION_DONE). Sem botao. ----
        campoEntrada = EditText(context).apply {
            setTextColor(corTexto)
            setHintTextColor(corApagado)
            hint = "digite o valor..."
            typeface = Typeface.MONOSPACE
            textSize = 14f
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(8), dp(10), dp(14), dp(10))
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        campoEntrada.setOnEditorActionListener { _, _, _ -> confirmarEntrada(); true }

        val caixaEntrada = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#252526"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), corAzul)
            }
        }
        caixaEntrada.addView(TextView(context).apply {
            text = ">"
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setTextColor(corAzul)
            setPadding(dp(14), 0, 0, 0)
        })
        caixaEntrada.addView(campoEntrada, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        linhaEntrada = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(corTerminal)
            setPadding(dp(10), dp(6), dp(10), dp(8))
            visibility = View.GONE
        }
        linhaEntrada.addView(caixaEntrada, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        colunaJanela.addView(linhaEntrada)

        containerJanela.addView(colunaJanela)

        layoutParamsJanela = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        raiz.addView(containerJanela, layoutParamsJanela)

        setContentView(raiz)
        window?.let { co.adilson889.typec.bordaABorda(it, raiz) }
    }

    private fun copiarSaida() {
        val limpo = ultimaSaida.replace(Regex("\u001B\\[[0-9;?]*[A-Za-z]"), "")
        val area = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        area.setPrimaryClip(ClipData.newPlainText("Terminal", limpo))
        Toast.makeText(context, "Saida copiada", Toast.LENGTH_SHORT).show()
    }

    /** Define o texto de saida (com escapes ANSI) a mostrar no terminal e exibe a janela. */
    fun mostrarSaida(textoComAnsi: String) {
        mostrarTerminal()
        ultimaSaida = textoComAnsi
        terminalView.mostrarSaida(textoComAnsi)
        rolarParaFim()
        show()
    }

    /** Mostra a área das View nativas (biblioteca layoutnativos) no lugar do terminal. */
    fun prepararAreaLayout(): FrameLayout {
        areaLayout.removeAllViews()
        areaLayout.visibility = View.VISIBLE
        scrollVertical.visibility = View.GONE
        if (!isShowing) show()
        return areaLayout
    }

    /** Volta a mostrar o terminal (fim do programa) e remove as View nativas. */
    fun mostrarTerminal() {
        areaLayout.removeAllViews()
        areaLayout.visibility = View.GONE
        scrollVertical.visibility = View.VISIBLE
    }

    /** Leva o scroll pro fim da saida (depois do layout, que é quando a altura nova existe). */
    private fun rolarParaFim() {
        scrollVertical.post { scrollVertical.fullScroll(View.FOCUS_DOWN) }
    }

    // -------------------------------------------------------------
    // FonteEntrada: pausa a execucao ate o utilizador digitar um valor
    // -------------------------------------------------------------

    override suspend fun pedirValor(promptLinha: Int): String {
        if (!isShowing) return ""
        liberarEntradaPendente("")

        linhaEntrada.visibility = View.VISIBLE
        campoEntrada.setText("")
        campoEntrada.requestFocus()
        rolarParaFim()
        campoEntrada.post {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(campoEntrada, InputMethodManager.SHOW_IMPLICIT)
        }

        val valor = suspendCoroutine<String> { continuacao ->
            continuacaoPendente = continuacao
        }

        linhaEntrada.visibility = View.GONE
        return valor
    }

    private fun confirmarEntrada() {
        liberarEntradaPendente(campoEntrada.text.toString())
    }

    private fun liberarEntradaPendente(valor: String) {
        val continuacao = continuacaoPendente ?: return
        continuacaoPendente = null
        continuacao.resume(valor)
    }

    /** Atualiza o terminal em tempo real durante a execucao. */
    fun atualizarSaidaParcial(textoComAnsi: String) {
        ultimaSaida = textoComAnsi
        terminalView.mostrarSaida(textoComAnsi)
        rolarParaFim()
    }

    // -------------------------------------------------------------
    // Botao de voltar: seta comprida para a esquerda (<--)
    // -------------------------------------------------------------

    private class BotaoVoltar(contexto: Context) : View(contexto) {
        private val densidade = contexto.resources.displayMetrics.density
        private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6EDF3")
            strokeWidth = 2f * densidade
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            style = Paint.Style.STROKE
        }
        private val seta = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val meio = 12f * densidade
            val ponta = 6f * densidade
            seta.reset()
            seta.moveTo(cx + meio, cy)
            seta.lineTo(cx - meio, cy)
            seta.moveTo(cx - meio + ponta, cy - ponta)
            seta.lineTo(cx - meio, cy)
            seta.lineTo(cx - meio + ponta, cy + ponta)
            canvas.drawPath(seta, pincel)
        }
    }
}
