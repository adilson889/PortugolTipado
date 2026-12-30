package co.adilson889.typec

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import co.adilson889.typec.diagnostico.Diagnostico
import co.adilson889.typec.diagnostico.Gravidade

// -------------------------------------------------------------
// Interface dos avisos e erros do editor:
//   - icones (circulo = erro, triangulo = aviso)
//   - BarraProblemas: faixa por baixo do editor com a mensagem da linha
//   - BalaoDiagnostico: balao ao tocar no icone da calha
//   - FolhaProblemas: lista de todos os problemas, agrupada por ficheiro
// Puramente apresentacao, como o CodeEditor.
// -------------------------------------------------------------

internal val COR_ERRO = Color.parseColor("#C62828")
internal val COR_AVISO = Color.parseColor("#B26A00")
private val COR_FUNDO = Color.BLACK
private val COR_PAINEL = Color.parseColor("#252526")
private val COR_BALAO = Color.parseColor("#2D2D30")
private val COR_BORDA = Color.parseColor("#3C3C3C")
private val COR_TEXTO = Color.parseColor("#E6E6E6")
private val COR_MUTED = Color.parseColor("#9A9A9A")

internal fun Context.dpPx(valor: Int): Int = (valor * resources.displayMetrics.density).toInt()

internal fun corDe(g: Gravidade): Int = if (g == Gravidade.ERRO) COR_ERRO else COR_AVISO

internal fun rotuloDe(g: Gravidade): String = if (g == Gravidade.ERRO) "ERRO" else "AVISO"

private val caminhoIcone = Path()

/** Desenha o icone da gravidade centrado em (cx, cy), com raio r. */
internal fun desenharIcone(canvas: Canvas, g: Gravidade, cx: Float, cy: Float, r: Float, pincel: Paint) {
    val estiloAntes = pincel.style
    val corAntes = pincel.color
    val larguraAntes = pincel.strokeWidth
    val pontaAntes = pincel.strokeCap

    pincel.style = Paint.Style.FILL
    pincel.color = corDe(g)
    val topoRisco: Float
    val fimRisco: Float
    val centroPonto: Float
    if (g == Gravidade.ERRO) {
        canvas.drawCircle(cx, cy, r, pincel)
        topoRisco = cy - r * 0.5f
        fimRisco = cy + r * 0.1f
        centroPonto = cy + r * 0.5f
    } else {
        caminhoIcone.reset()
        caminhoIcone.moveTo(cx, cy - r)
        caminhoIcone.lineTo(cx + r, cy + r * 0.85f)
        caminhoIcone.lineTo(cx - r, cy + r * 0.85f)
        caminhoIcone.close()
        canvas.drawPath(caminhoIcone, pincel)
        topoRisco = cy - r * 0.15f
        fimRisco = cy + r * 0.3f
        centroPonto = cy + r * 0.62f
    }

    pincel.color = Color.WHITE
    pincel.style = Paint.Style.STROKE
    pincel.strokeWidth = r * 0.28f
    pincel.strokeCap = Paint.Cap.ROUND
    canvas.drawLine(cx, topoRisco, cx, fimRisco, pincel)
    pincel.style = Paint.Style.FILL
    canvas.drawCircle(cx, centroPonto, r * 0.15f, pincel)

    pincel.style = estiloAntes
    pincel.color = corAntes
    pincel.strokeWidth = larguraAntes
    pincel.strokeCap = pontaAntes
}

internal class IconeGravidadeView(contexto: Context, gravidadeInicial: Gravidade) : View(contexto) {
    var gravidade: Gravidade = gravidadeInicial
        set(valor) {
            if (field != valor) {
                field = valor
                invalidate()
            }
        }

    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) / 2f - 1f
        desenharIcone(canvas, gravidade, width / 2f, height / 2f, r, pincel)
    }
}

private fun rippleDe(c: Context): Drawable? {
    val tv = TypedValue()
    return if (c.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) c.getDrawable(tv.resourceId) else null
}

private fun pilula(c: Context, texto: String, g: Gravidade): TextView {
    return TextView(c).apply {
        text = texto
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.WHITE)
        setPadding(c.dpPx(6), c.dpPx(2), c.dpPx(6), c.dpPx(2))
        background = GradientDrawable().apply {
            setColor(corDe(g))
            cornerRadius = c.dpPx(4).toFloat()
        }
    }
}

// -------------------------------------------------------------
// Faixa por baixo do editor: mostra a mensagem do problema da
// linha onde esta o cursor (ou o primeiro erro, se a linha estiver
// limpa). Toque abre a lista completa.
// -------------------------------------------------------------
class BarraProblemas(contexto: Context) : LinearLayout(contexto) {

    var aoToque: (() -> Unit)? = null

    private val icone = IconeGravidadeView(contexto, Gravidade.ERRO)
    private val etiqueta = TextView(contexto)
    private val linhaTxt = TextView(contexto)
    private val mensagem = TextView(contexto)
    private val contador = TextView(contexto)
    private val conteudo = LinearLayout(contexto)

    private fun dp(valor: Int): Int = context.dpPx(valor)

    init {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        setBackgroundColor(COR_PAINEL)

        addView(View(contexto).apply { setBackgroundColor(COR_BORDA) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))

        conteudo.orientation = LinearLayout.HORIZONTAL
        conteudo.gravity = Gravity.CENTER_VERTICAL
        conteudo.setPadding(dp(12), 0, dp(12), 0)
        conteudo.isClickable = true
        conteudo.setOnClickListener { aoToque?.invoke() }

        conteudo.addView(icone, LinearLayout.LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(8) })

        etiqueta.textSize = 10f
        etiqueta.setTypeface(null, Typeface.BOLD)
        conteudo.addView(etiqueta, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })

        linhaTxt.textSize = 12f
        linhaTxt.typeface = Typeface.MONOSPACE
        linhaTxt.setTextColor(COR_MUTED)
        conteudo.addView(linhaTxt, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })

        mensagem.textSize = 13f
        mensagem.setTextColor(COR_TEXTO)
        mensagem.maxLines = 1
        mensagem.ellipsize = TextUtils.TruncateAt.END
        conteudo.addView(mensagem, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        contador.textSize = 11f
        contador.setTypeface(null, Typeface.BOLD)
        contador.setTextColor(COR_MUTED)
        contador.gravity = Gravity.CENTER
        contador.setPadding(dp(8), dp(2), dp(8), dp(2))
        contador.background = GradientDrawable().apply {
            setStroke(dp(1), COR_BORDA)
            cornerRadius = dp(10).toFloat()
        }
        conteudo.addView(contador, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })

        addView(conteudo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)))
    }

    fun mostrar(lista: List<Diagnostico>, linhaCursor: Int, desatualizado: Boolean) {
        if (lista.isEmpty()) {
            visibility = View.GONE
            return
        }
        visibility = View.VISIBLE
        val d = lista.firstOrNull { it.linha == linhaCursor && it.gravidade == Gravidade.ERRO }
            ?: lista.firstOrNull { it.linha == linhaCursor }
            ?: lista.firstOrNull { it.gravidade == Gravidade.ERRO }
            ?: lista.first()

        icone.gravidade = d.gravidade
        etiqueta.text = rotuloDe(d.gravidade)
        etiqueta.setTextColor(Color.WHITE)
        etiqueta.setPadding(dp(6), dp(2), dp(6), dp(2))
        etiqueta.background = GradientDrawable().apply {
            setColor(corDe(d.gravidade))
            cornerRadius = dp(4).toFloat()
        }
        linhaTxt.text = "L" + d.linha
        mensagem.text = d.mensagem
        contador.text = lista.size.toString()
        contador.visibility = if (lista.size > 1) View.VISIBLE else View.GONE
        conteudo.alpha = if (desatualizado) 0.5f else 1f
    }
}

// -------------------------------------------------------------
// Balao junto a linha: aparece ao tocar no icone da calha.
// -------------------------------------------------------------
internal object BalaoDiagnostico {

    private var popup: PopupWindow? = null

    fun fechar() {
        popup?.dismiss()
        popup = null
    }

    /**
     * xTela / yAbaixo / yAcima: coordenadas no ecra. O balao abre por baixo da
     * linha (yAbaixo) ou por cima (yAcima) quando nao cabe.
     */
    fun mostrar(ancora: View, lista: List<Diagnostico>, xTela: Int, yAbaixo: Int, yAcima: Int) {
        fechar()
        if (lista.isEmpty()) return
        val c = ancora.context
        val pior = if (lista.any { it.gravidade == Gravidade.ERRO }) Gravidade.ERRO else Gravidade.AVISO

        val conteudo = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(COR_BALAO)
                cornerRadius = c.dpPx(10).toFloat()
                setStroke(c.dpPx(1), corDe(pior))
            }
            setPadding(c.dpPx(12), c.dpPx(10), c.dpPx(12), c.dpPx(10))
        }
        lista.forEachIndexed { i, d ->
            if (i > 0) {
                conteudo.addView(View(c).apply { setBackgroundColor(COR_BORDA) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                        topMargin = c.dpPx(8)
                        bottomMargin = c.dpPx(8)
                    })
            }
            conteudo.addView(blocoDe(c, d))
        }

        val ecra = c.resources.displayMetrics
        val largura = minOf(c.dpPx(320), ecra.widthPixels - c.dpPx(24))
        conteudo.measure(
            View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val altura = conteudo.measuredHeight
        val cabeAbaixo = yAbaixo + altura + c.dpPx(8) < ecra.heightPixels - c.dpPx(120)
        val y = if (cabeAbaixo) yAbaixo + c.dpPx(6) else (yAcima - altura - c.dpPx(6)).coerceAtLeast(c.dpPx(24))
        val x = xTela.coerceIn(c.dpPx(12), (ecra.widthPixels - largura - c.dpPx(12)).coerceAtLeast(c.dpPx(12)))

        val janela = PopupWindow(conteudo, largura, ViewGroup.LayoutParams.WRAP_CONTENT, false)
        janela.isOutsideTouchable = true
        janela.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        janela.showAtLocation(ancora, Gravity.NO_GRAVITY, x, y)
        popup = janela
        conteudo.postDelayed({ if (popup === janela) fechar() }, 7000)
    }

    private fun blocoDe(c: Context, d: Diagnostico): View {
        val bloco = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

        val cabecalho = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        cabecalho.addView(IconeGravidadeView(c, d.gravidade),
            LinearLayout.LayoutParams(c.dpPx(16), c.dpPx(16)).apply { rightMargin = c.dpPx(8) })
        cabecalho.addView(pilula(c, rotuloDe(d.gravidade), d.gravidade),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = c.dpPx(8) })
        cabecalho.addView(TextView(c).apply {
            text = "linha " + d.linha
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(COR_MUTED)
        })
        bloco.addView(cabecalho)

        bloco.addView(TextView(c).apply {
            text = d.mensagem
            textSize = 14f
            setTextColor(COR_TEXTO)
            setPadding(0, c.dpPx(6), 0, 0)
        })

        val sugestao = d.sugestao
        if (!sugestao.isNullOrEmpty()) {
            bloco.addView(TextView(c).apply {
                text = "Sugestão: " + sugestao
                textSize = 13f
                setTextColor(COR_MUTED)
                setPadding(0, c.dpPx(4), 0, 0)
            })
        }
        return bloco
    }
}

// -------------------------------------------------------------
// Lista de todos os problemas do projeto, agrupada por ficheiro.
// Toque num item: abre o ficheiro e vai para a linha.
// -------------------------------------------------------------
class FolhaProblemas(
    private val contexto: Context,
    private val problemas: Map<String, List<Diagnostico>>,
    private val arquivoAtual: String,
    private val aoEscolher: (String, Diagnostico) -> Unit
) {

    private class ScrollMax(c: Context, private val maximo: Int) : ScrollView(c) {
        override fun onMeasure(larguraSpec: Int, alturaSpec: Int) {
            super.onMeasure(larguraSpec, View.MeasureSpec.makeMeasureSpec(maximo, View.MeasureSpec.AT_MOST))
        }
    }

    fun mostrar() {
        val c = contexto
        val dialogo = Dialog(c)
        dialogo.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val raio = c.dpPx(18).toFloat()
        val raiz = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(COR_PAINEL)
                cornerRadii = floatArrayOf(raio, raio, raio, raio, 0f, 0f, 0f, 0f)
            }
            setPadding(0, c.dpPx(10), 0, c.dpPx(12))
        }

        raiz.addView(View(c).apply {
            background = GradientDrawable().apply {
                setColor(COR_BORDA)
                cornerRadius = c.dpPx(2).toFloat()
            }
        }, LinearLayout.LayoutParams(c.dpPx(36), c.dpPx(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = c.dpPx(12)
        })

        val totalErros = problemas.values.sumOf { l -> l.count { it.gravidade == Gravidade.ERRO } }
        val totalAvisos = problemas.values.sumOf { l -> l.size } - totalErros

        raiz.addView(TextView(c).apply {
            text = "Problemas"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(COR_TEXTO)
            setPadding(c.dpPx(16), 0, c.dpPx(16), 0)
        })
        raiz.addView(TextView(c).apply {
            text = resumo(totalErros, totalAvisos, problemas.size)
            textSize = 12f
            setTextColor(COR_MUTED)
            setPadding(c.dpPx(16), c.dpPx(2), c.dpPx(16), c.dpPx(8))
        })

        val lista = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        if (problemas.isEmpty()) {
            lista.addView(TextView(c).apply {
                text = "Nenhum problema encontrado."
                textSize = 14f
                setTextColor(COR_MUTED)
                setPadding(c.dpPx(16), c.dpPx(16), c.dpPx(16), c.dpPx(16))
            })
        }
        problemas.forEach { (arquivo, itens) ->
            lista.addView(cabecalhoDoFicheiro(arquivo, itens))
            itens.forEach { d -> lista.addView(linhaDoProblema(arquivo, d, dialogo)) }
        }
        val maximo = (c.resources.displayMetrics.heightPixels * 0.6f).toInt()
        val rolagem = ScrollMax(c, maximo).apply { addView(lista) }
        raiz.addView(rolagem, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        dialogo.setContentView(raiz)
        dialogo.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
        }
        dialogo.show()
    }

    private fun resumo(erros: Int, avisos: Int, ficheiros: Int): String {
        val partes = ArrayList<String>()
        if (erros > 0) partes.add(if (erros == 1) "1 erro" else "$erros erros")
        if (avisos > 0) partes.add(if (avisos == 1) "1 aviso" else "$avisos avisos")
        if (partes.isEmpty()) return "Tudo certo"
        partes.add(if (ficheiros == 1) "1 ficheiro" else "$ficheiros ficheiros")
        return partes.joinToString("  ·  ")
    }

    private fun cabecalhoDoFicheiro(arquivo: String, itens: List<Diagnostico>): View {
        val c = contexto
        val erros = itens.count { it.gravidade == Gravidade.ERRO }
        val avisos = itens.size - erros
        val linha = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(COR_FUNDO)
            setPadding(c.dpPx(16), c.dpPx(8), c.dpPx(16), c.dpPx(8))
        }
        val nome = if (arquivo == arquivoAtual) "$arquivo  (aberto)" else arquivo
        linha.addView(TextView(c).apply {
            text = nome
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COR_TEXTO)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (erros > 0) linha.addView(contadorColorido(erros, Gravidade.ERRO))
        if (avisos > 0) linha.addView(contadorColorido(avisos, Gravidade.AVISO))
        return linha
    }

    private fun contadorColorido(n: Int, g: Gravidade): View {
        val c = contexto
        val caixa = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        caixa.addView(IconeGravidadeView(c, g), LinearLayout.LayoutParams(c.dpPx(14), c.dpPx(14)).apply { leftMargin = c.dpPx(10); rightMargin = c.dpPx(4) })
        caixa.addView(TextView(c).apply {
            text = n.toString()
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(corDe(g))
        })
        return caixa
    }

    private fun linhaDoProblema(arquivo: String, d: Diagnostico, dialogo: Dialog): View {
        val c = contexto
        val linha = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(c.dpPx(16), c.dpPx(10), c.dpPx(16), c.dpPx(10))
            isClickable = true
            rippleDe(c)?.let { background = it }
            setOnClickListener {
                dialogo.dismiss()
                aoEscolher(arquivo, d)
            }
        }
        linha.addView(IconeGravidadeView(c, d.gravidade),
            LinearLayout.LayoutParams(c.dpPx(18), c.dpPx(18)).apply {
                topMargin = c.dpPx(1)
                rightMargin = c.dpPx(12)
            })

        val coluna = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        coluna.addView(TextView(c).apply {
            text = d.mensagem
            textSize = 14f
            setTextColor(COR_TEXTO)
        })
        val detalhe = StringBuilder("linha ").append(d.linha)
        val sugestao = d.sugestao
        if (!sugestao.isNullOrEmpty()) detalhe.append("  ·  sugestão: ").append(sugestao)
        coluna.addView(TextView(c).apply {
            text = detalhe.toString()
            textSize = 12f
            setTextColor(COR_MUTED)
            setPadding(0, c.dpPx(2), 0, 0)
        })
        linha.addView(coluna, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return linha
    }
}
