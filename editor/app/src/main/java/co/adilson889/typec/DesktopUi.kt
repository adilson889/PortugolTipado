package co.adilson889.typec

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

private val COR_BARRA_VS = Color.parseColor("#2D2D30")
private val COR_TEXTO_VS = Color.parseColor("#C4C7C5")
private val COR_APAGADO_VS = Color.parseColor("#7A7A82")
private val COR_AZUL_VS = Color.parseColor("#8AB4F8")
private val COR_TOQUE_VS = Color.parseColor("#12324F")

private enum class IconeVs { FICHEIROS, PESQUISA, EXECUTAR, GERADO, PROBLEMAS, COPIAR, MENU, LAPIS }

private class IconeVsView(contexto: Context, tipoInicial: IconeVs) : View(contexto) {
    var tipo = tipoInicial
        set(valor) {
            field = valor
            invalidate()
        }
    var cor = COR_APAGADO_VS
        set(valor) {
            field = valor
            invalidate()
        }
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val caminho = Path()

    private fun linhas(canvas: Canvas, vararg p: Float) {
        caminho.reset()
        caminho.moveTo(p[0], p[1])
        var i = 2
        while (i < p.size) {
            caminho.lineTo(p[i], p[i + 1])
            i += 2
        }
        canvas.drawPath(caminho, pincel)
    }

    override fun onDraw(canvas: Canvas) {
        val escala = minOf(width, height) / 24f
        canvas.save()
        canvas.translate((width - 24f * escala) / 2f, (height - 24f * escala) / 2f)
        canvas.scale(escala, escala)
        pincel.color = cor
        when (tipo) {
            IconeVs.FICHEIROS -> {
                linhas(canvas, 8f, 3f, 16f, 3f, 20f, 7f, 20f, 16f, 8f, 16f, 8f, 3f)
                linhas(canvas, 8f, 7f, 4f, 7f, 4f, 21f, 15f, 21f, 15f, 16f)
            }
            IconeVs.PESQUISA -> {
                canvas.drawCircle(14f, 10f, 6.5f, pincel)
                canvas.drawLine(9f, 15f, 3f, 21f, pincel)
            }
            IconeVs.EXECUTAR -> linhas(canvas, 7f, 4f, 20f, 12f, 7f, 20f, 7f, 4f)
            IconeVs.GERADO -> {
                linhas(canvas, 8f, 7f, 3f, 12f, 8f, 17f)
                linhas(canvas, 16f, 7f, 21f, 12f, 16f, 17f)
                canvas.drawLine(14f, 5f, 10f, 19f, pincel)
            }
            IconeVs.PROBLEMAS -> {
                canvas.drawOval(RectF(3f, 3f, 21f, 21f), pincel)
                canvas.drawLine(12f, 7.5f, 12f, 13f, pincel)
                canvas.drawLine(12f, 16.5f, 12f, 16.6f, pincel)
            }
            IconeVs.MENU -> {
                canvas.drawLine(4f, 6f, 20f, 6f, pincel)
                canvas.drawLine(4f, 12f, 20f, 12f, pincel)
                canvas.drawLine(4f, 18f, 20f, 18f, pincel)
            }
            IconeVs.LAPIS -> {
                linhas(canvas, 4f, 20f, 5f, 15f, 16f, 4f, 20f, 8f, 9f, 19f, 4f, 20f)
                canvas.drawLine(14f, 6f, 18f, 10f, pincel)
            }
            IconeVs.COPIAR -> {
                canvas.drawRoundRect(RectF(8f, 8f, 20f, 21f), 2f, 2f, pincel)
                linhas(canvas, 5f, 15f, 5f, 4f, 15f, 4f)
            }
        }
        canvas.restore()
    }
}

/**
 * Molduras do modo desktop (paisagem): barra de titulo com o icone do app no
 * canto, barra de atividades a esquerda e barra de estado em baixo.
 * Cada botao ou item de menu chama [acao] com o seu identificador.
 */
class DesktopUi(private val contexto: Context, private val acao: (String) -> Unit) {

    private fun dp(v: Int): Int = (v * contexto.resources.displayMetrics.density).toInt()

    private val titulo = texto("", 12f, COR_APAGADO_VS).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.MIDDLE
    }
    private val estadoProblemas = texto("", 11f, Color.WHITE)
    private val estadoPosicao = texto("", 11f, Color.WHITE)

    private lateinit var iconeFicheiros: IconeVsView
    private lateinit var marcaFicheiros: View

    private lateinit var geradoRetrato: IconeVsView
    private lateinit var geradoAtividade: IconeVsView
    private lateinit var copiarRetrato: View

    /** Retrato: os mesmos icones, pequenos e repartidos no topo. */
    val barraRetrato: View = construirRetrato()

    private fun construirRetrato(): View {
        val barra = LinearLayout(contexto).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(COR_BARRA_VS)
        }
        val altura = LinearLayout.LayoutParams.MATCH_PARENT

        fun celula(vista: View, lado: Int, descricao: String): FrameLayout {
            val caixa = FrameLayout(contexto).apply { contentDescription = descricao }
            caixa.addView(vista, FrameLayout.LayoutParams(dp(lado), dp(lado), Gravity.CENTER))
            barra.addView(caixa, LinearLayout.LayoutParams(0, altura, 1f))
            return caixa
        }

        fun botao(tipo: IconeVs, descricao: String, id: String): Pair<IconeVsView, View> {
            val icone = IconeVsView(contexto, tipo).apply { cor = COR_TEXTO_VS }
            val caixa = celula(icone, 19, descricao)
            caixa.background = fundoToque()
            caixa.setOnClickListener { acao(id) }
            return icone to caixa
        }

        botao(IconeVs.MENU, "Explorador", "explorador")
        botao(IconeVs.PESQUISA, "Pesquisar", "pesquisar")
        botao(IconeVs.EXECUTAR, "Executar", "executar").first.cor = COR_AZUL_VS
        geradoRetrato = botao(IconeVs.GERADO, "Codigo gerado", "gerado").first
        botao(IconeVs.PROBLEMAS, "Problemas", "problemas")
        copiarRetrato = botao(IconeVs.COPIAR, "Copiar codigo gerado", "copiarGerado").second
        copiarRetrato.visibility = View.GONE
        barra.addView(menu("Dividir", "Um painel" to "painel1", "Duas colunas" to "colunas", "Duas linhas" to "linhas", "Grade" to "grade"),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        return barra
    }

    fun marcarGerado(ativo: Boolean) {
        // Com o codigo gerado aberto, o icone vira lapis (voltar ao editor)
        val tipo = if (ativo) IconeVs.LAPIS else IconeVs.GERADO
        geradoRetrato.tipo = tipo
        geradoAtividade.tipo = tipo
        geradoRetrato.cor = if (ativo) COR_AZUL_VS else COR_TEXTO_VS
        geradoAtividade.cor = if (ativo) Color.WHITE else COR_APAGADO_VS
        copiarRetrato.visibility = if (ativo) View.VISIBLE else View.GONE
    }

    val barraTitulo: View = construirTitulo()
    val barraAtividade: View = construirAtividade()
    val barraEstado: View = construirEstado()

    private fun texto(valor: String, tamanho: Float, cor: Int) = TextView(contexto).apply {
        text = valor
        textSize = tamanho
        setTextColor(cor)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun fundoToque() = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(COR_TOQUE_VS))
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
    }

    private fun menu(nome: String, vararg itens: Pair<String, String>) = texto(nome, 12f, COR_TEXTO_VS).apply {
        setPadding(dp(9), 0, dp(9), 0)
        background = fundoToque()
        setOnClickListener { ancora ->
            val janela = MenuEscuro.criar(contexto, itens.map { item -> ItemMenu(item.first) { acao(item.second) } }, true)
            val posicao = IntArray(2)
            ancora.getLocationInWindow(posicao)
            MenuEscuro.mostrar(janela, ancora, posicao[0], posicao[1] + ancora.height)
        }
    }

    private fun construirTitulo(): View {
        val barra = LinearLayout(contexto).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(COR_BARRA_VS)
        }
        val altura = LinearLayout.LayoutParams.MATCH_PARENT

        val icone = ImageView(contexto).apply {
            setImageResource(R.drawable.ic_port)
            contentDescription = "PortugolTipado"
        }
        barra.addView(icone, LinearLayout.LayoutParams(dp(20), dp(20)).apply { setMargins(dp(13), 0, dp(13), 0) })

        listOf(
            menu("Ficheiro", "Novo ficheiro" to "novo", "Nova pasta" to "pasta", "Guardar" to "guardar", "Importar" to "importar"),
            menu("Editar", "Desfazer" to "desfazer", "Refazer" to "refazer", "Comentar linha" to "comentar", "Selecionar tudo" to "tudo", "Copiar codigo gerado" to "copiarGerado"),
            menu("Ver", "Explorador" to "explorador", "Codigo" to "codigo", "Codigo gerado" to "gerado", "Problemas" to "problemas", "Um painel" to "painel1", "Duas colunas" to "colunas", "Duas linhas" to "linhas", "Grade" to "grade"),
            menu("Executar", "Executar programa" to "executar")
        ).forEach { barra.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, altura)) }

        barra.addView(titulo, LinearLayout.LayoutParams(0, altura, 1f))

        val executar = FrameLayout(contexto).apply {
            contentDescription = "Executar"
            background = fundoToque()
            setOnClickListener { acao("executar") }
            addView(IconeVsView(contexto, IconeVs.EXECUTAR).apply { cor = COR_AZUL_VS },
                FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
        }
        barra.addView(executar, LinearLayout.LayoutParams(dp(48), altura))
        return barra
    }

    private fun construirAtividade(): View {
        val barra = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COR_BARRA_VS)
        }

        fun botao(tipo: IconeVs, descricao: String, id: String) {
            val caixa = FrameLayout(contexto).apply {
                contentDescription = descricao
                background = fundoToque()
                setOnClickListener { acao(id) }
            }
            val icone = IconeVsView(contexto, tipo)
            if (tipo == IconeVs.GERADO) geradoAtividade = icone
            caixa.addView(icone, FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER))
            if (tipo == IconeVs.FICHEIROS) {
                iconeFicheiros = icone
                marcaFicheiros = View(contexto).apply { setBackgroundColor(COR_AZUL_VS) }
                caixa.addView(marcaFicheiros, FrameLayout.LayoutParams(dp(2), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))
            }
            // Altura repartida: cabe mesmo com o teclado aberto
            barra.addView(caixa, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                height = 0
            })
        }

        botao(IconeVs.FICHEIROS, "Explorador", "explorador")
        botao(IconeVs.PESQUISA, "Pesquisar", "pesquisar")
        botao(IconeVs.EXECUTAR, "Executar", "executar")
        botao(IconeVs.GERADO, "Codigo gerado", "gerado")
        botao(IconeVs.PROBLEMAS, "Problemas", "problemas")
        barra.addView(View(contexto), LinearLayout.LayoutParams(1, 0, 1.5f))
        return barra
    }

    private fun construirEstado(): View {
        val barra = LinearLayout(contexto).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(COR_TOQUE_VS)
            setPadding(dp(10), 0, dp(10), 0)
        }
        val altura = LinearLayout.LayoutParams.MATCH_PARENT
        estadoProblemas.setOnClickListener { acao("problemas") }
        barra.addView(estadoProblemas, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, altura))
        barra.addView(View(contexto), LinearLayout.LayoutParams(0, 1, 1f))
        barra.addView(estadoPosicao, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, altura))
        return barra
    }

    /** So escreve quando muda, porque e chamado antes de cada desenho do editor. */
    private fun mudar(vista: TextView, valor: String) {
        if (vista.text.toString() != valor) vista.text = valor
    }

    fun atualizar(ficheiro: String, linha: Int, coluna: Int, erros: Int, avisos: Int) {
        mudar(titulo, "$ficheiro - PortugolTipado")
        mudar(estadoProblemas, "Erros: $erros   Avisos: $avisos")
        mudar(estadoPosicao, "Lin $linha, Col $coluna    UTF-8    PortugolTipado")
    }

    fun marcarExplorador(ativo: Boolean) {
        iconeFicheiros.cor = if (ativo) Color.WHITE else COR_APAGADO_VS
        marcaFicheiros.visibility = if (ativo) View.VISIBLE else View.INVISIBLE
    }
}
