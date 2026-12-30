package co.adilson889.typec

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.StyleSpan
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.EditText
import co.adilson889.typec.diagnostico.Diagnostico
import co.adilson889.typec.diagnostico.Gravidade
import co.adilson889.typec.lexer.RegrasCorpo
import kotlin.concurrent.thread
import kotlin.math.abs

// -------------------------------------------------------------
// Editor de código com calha de números de linha e marcadores
// de diagnóstico: ícone na margem (círculo = erro, triângulo = aviso)
// e sublinhado ondulado na palavra (ou no resto da linha).
// Puramente apresentação — não conhece Lexer/Parser/Transpilador.
// -------------------------------------------------------------
class CodeEditor(context: Context) : EditText(context) {

    private val corNumero = Color.parseColor("#A89F8C")
    private val corNumeroErro = Color.parseColor("#C62828")
    private val corNumeroAviso = Color.parseColor("#B26A00")

    private val gutterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = corNumero
        textAlign = Paint.Align.RIGHT
    }

    private val iconePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val onduladoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val caminhoOndulado = Path()

    private var larguraCalha = 0
    private var margemCalha: LeadingMarginSpan.Standard? = null
    private val areaVisivel = Rect()

    /** Marcadores atuais (vazios se o código estiver limpo). */
    var diagnosticos: List<Diagnostico> = emptyList()
        private set
    private var porLinha: Map<Int, List<Diagnostico>> = emptyMap()

    /** Verdadeiro entre uma tecla e o fim da verificação: os marcadores ficam escondidos. */
    var desatualizado: Boolean = false
        private set

    /** Chamado quando os marcadores mudam: (lista, desatualizado). */
    var aoMudarDiagnosticos: ((List<Diagnostico>, Boolean) -> Unit)? = null

    /** Chamado quando o cursor muda de linha (1-indexada). */
    var aoMudarLinha: ((Int) -> Unit)? = null

    /** Toque no ícone da calha: (problemas da linha, x do ecrã, y por baixo da linha, y por cima da linha). */
    var aoTocarMarcador: ((List<Diagnostico>, Int, Int, Int) -> Unit)? = null

    private var ultimaLinhaCursor = -1
    private var toqueNaCalha = false
    private var toqueX = 0f
    private var toqueY = 0f
    private val tolerancia = ViewConfiguration.get(context).scaledTouchSlop

    private fun dp(valor: Int): Int = (valor * resources.displayMetrics.density).toInt()

    init {
        onduladoPaint.strokeWidth = dp(1).toFloat().coerceAtLeast(2f)
    }

    fun atualizarCalha() {
        gutterPaint.textSize = textSize
        val digitos = lineCount.toString().length.coerceAtLeast(2)
        val nova = (gutterPaint.measureText("0".repeat(digitos)) + dp(34)).toInt()
        val texto = text ?: return

        val atual = margemCalha
        val cobreTudo = atual != null &&
            texto.getSpanStart(atual) == 0 &&
            texto.getSpanEnd(atual) == texto.length
        if (nova != larguraCalha || !cobreTudo) {
            larguraCalha = nova
            if (atual != null) texto.removeSpan(atual)
            val novaMargem = LeadingMarginSpan.Standard(larguraCalha)
            texto.setSpan(novaMargem, 0, texto.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            margemCalha = novaMargem
        }
    }

    fun definirDiagnosticos(lista: List<Diagnostico>) {
        diagnosticos = lista
        porLinha = lista.groupBy { it.linha }
        desatualizado = false
        invalidate()
        aoMudarDiagnosticos?.invoke(lista, false)
    }

    fun limparDiagnosticos() {
        if (diagnosticos.isEmpty() && !desatualizado) return
        diagnosticos = emptyList()
        porLinha = emptyMap()
        desatualizado = false
        invalidate()
        aoMudarDiagnosticos?.invoke(emptyList(), false)
    }

    /** O texto mudou: esconde ícones e sublinhados até a próxima verificação. */
    fun marcarDesatualizado() {
        if (diagnosticos.isEmpty() || desatualizado) return
        desatualizado = true
        invalidate()
        aoMudarDiagnosticos?.invoke(diagnosticos, true)
    }

    /** Leva o cursor à posição 'inicio' (ou ao começo da linha, se não houver posição). */
    fun irParaLinha(linha1: Int, inicio: Int = -1) {
        val t = text ?: return
        var destino = inicio
        if (destino < 0 || destino > t.length) {
            var idx = 0
            var n = 1
            while (n < linha1) {
                val p = t.indexOf('\n', idx)
                if (p < 0) break
                idx = p + 1
                n++
            }
            destino = idx
        }
        requestFocus()
        setSelection(destino.coerceIn(0, t.length))
    }

    private fun gravidadeMaxima(lista: List<Diagnostico>?): Gravidade? {
        if (lista == null || lista.isEmpty()) return null
        return if (lista.any { it.gravidade == Gravidade.ERRO }) Gravidade.ERRO else Gravidade.AVISO
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        val l = layout ?: return
        val t = text ?: return
        if (selStart < 0) return
        val linha1 = l.getLineForOffset(selStart.coerceAtMost(t.length)) + 1
        if (linha1 != ultimaLinhaCursor) {
            ultimaLinhaCursor = linha1
            aoMudarLinha?.invoke(linha1)
        }
    }

    override fun onTouchEvent(evento: MotionEvent): Boolean {
        when (evento.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                toqueX = evento.x
                toqueY = evento.y
                toqueNaCalha = larguraCalha > 0 && (evento.x + scrollX) < paddingLeft + larguraCalha
            }
            MotionEvent.ACTION_MOVE -> {
                if (toqueNaCalha && (abs(evento.x - toqueX) > tolerancia || abs(evento.y - toqueY) > tolerancia)) {
                    toqueNaCalha = false
                }
            }
            MotionEvent.ACTION_UP -> {
                if (toqueNaCalha) {
                    toqueNaCalha = false
                    tratarToqueNaCalha(evento)
                }
            }
            MotionEvent.ACTION_CANCEL -> toqueNaCalha = false
        }
        return super.onTouchEvent(evento)
    }

    private fun tratarToqueNaCalha(evento: MotionEvent) {
        if (desatualizado || porLinha.isEmpty()) return
        val l = layout ?: return
        val indice = l.getLineForVertical((evento.y + scrollY - paddingTop).toInt().coerceAtLeast(0))
        val lista = porLinha[indice + 1] ?: return
        val posicao = IntArray(2)
        getLocationOnScreen(posicao)
        val topo = posicao[1] + (l.getLineTop(indice) + paddingTop - scrollY)
        val fundo = posicao[1] + (l.getLineBottom(indice) + paddingTop - scrollY)
        aoTocarMarcador?.invoke(lista, posicao[0] + dp(8), fundo, topo)
    }

    private fun desenharOndulado(canvas: Canvas, l: Layout, i: Int, baseline: Int, d: Diagnostico) {
        val t = text ?: return
        val inicioLinha = l.getLineStart(i)
        var fimLinha = l.getLineEnd(i)
        if (fimLinha > inicioLinha && t[fimLinha - 1] == '\n') fimLinha--

        val a: Int
        val b: Int
        if (d.ehDePalavra) {
            a = maxOf(d.inicio, inicioLinha)
            b = minOf(d.fim, fimLinha)
        } else {
            var p = inicioLinha
            while (p < fimLinha && t[p].isWhitespace()) p++
            a = p
            b = fimLinha
        }
        if (b <= a) return

        val x1 = paddingLeft + l.getPrimaryHorizontal(a)
        val x2 = paddingLeft + l.getPrimaryHorizontal(b)
        val y = baseline + dp(3).toFloat()
        val amplitude = dp(3) / 2f
        val passo = dp(3).toFloat().coerceAtLeast(3f)

        onduladoPaint.color = corDe(d.gravidade)
        caminhoOndulado.reset()
        caminhoOndulado.moveTo(x1, y)
        var x = x1
        var alto = true
        while (x < x2) {
            x = minOf(x + passo, x2)
            caminhoOndulado.lineTo(x, if (alto) y - amplitude else y + amplitude)
            alto = !alto
        }
        canvas.drawPath(caminhoOndulado, onduladoPaint)
    }

    private var desenhando = false

    override fun getExtendedPaddingBottom(): Int =
        if (desenhando) 0 else super.getExtendedPaddingBottom()

    override fun getCompoundPaddingRight(): Int =
        if (desenhando) 0 else super.getCompoundPaddingRight()

    override fun onDraw(canvas: Canvas) {
        val layoutAtual = layout
        if (layoutAtual != null && larguraCalha > 0 && lineCount > 0) {
            gutterPaint.textSize = textSize
            canvas.getClipBounds(areaVisivel)
            val primeira = layoutAtual.getLineForVertical((areaVisivel.top - paddingTop).coerceAtLeast(0))
            val ultima = layoutAtual.getLineForVertical((areaVisivel.bottom - paddingTop).coerceAtLeast(0))

            val x = (paddingLeft + larguraCalha - dp(16)).toFloat()
            val xIcone = (paddingLeft + larguraCalha - dp(8)).toFloat()
            val raioIcone = dp(5).toFloat()
            val mostrar = !desatualizado

            for (i in primeira..ultima.coerceAtMost(lineCount - 1)) {
                val baseline = layoutAtual.getLineBaseline(i) + paddingTop
                val linha1 = i + 1
                val naLinha = if (mostrar) porLinha[linha1] else null
                val gravidade = gravidadeMaxima(naLinha)

                gutterPaint.color = when (gravidade) {
                    Gravidade.ERRO -> corNumeroErro
                    Gravidade.AVISO -> corNumeroAviso
                    null -> corNumero
                }
                canvas.drawText(linha1.toString(), x, baseline.toFloat(), gutterPaint)

                if (naLinha != null && gravidade != null) {
                    desenharIcone(canvas, gravidade, xIcone, baseline - dp(5).toFloat(), raioIcone, iconePaint)
                    for (d in naLinha) desenharOndulado(canvas, layoutAtual, i, baseline, d)
                }
            }
        }
        desenhando = true
        try {
            super.onDraw(canvas)
        } finally {
            desenhando = false
        }
    }
}

// -------------------------------------------------------------
// Realce de sintaxe + indentação automática + verificação ao vivo.
//
// Ao escrever, o realce corre logo (é rápido). A verificação
// (Lexer + Parser + Validador) corre 800ms depois da última tecla,
// numa thread, para não travar a escrita. Se o código tiver erro,
// o editor marca a linha; se estiver bom, limpa os marcadores.
// Enquanto se escreve, os marcadores ficam escondidos (desatualizados).
//
// A verificação é passada de fora, pelo MainActivity, para esta
// classe não depender do Lexer, Parser e Validador diretamente.
// -------------------------------------------------------------
class RealceTypeC(
    private val editor: CodeEditor,
    private val ehYaml: () -> Boolean = { false },
    private val aoVerificar: ((String) -> Unit)? = null
) : TextWatcher {

    private val corPalavraChave = Color.parseColor("#FF7BAC")
    private val corTipo = Color.parseColor("#8AB4F8")
    private val corModificador = Color.parseColor("#4DD0C1")
    private val corTexto = Color.parseColor("#F0A070")
    private val corNumero = Color.parseColor("#7EE2A8")
    private val corComentario = Color.parseColor("#8A8A8A")
    private val corFuncao = Color.parseColor("#E5C07B")
    private val corConstante = Color.parseColor("#6CC7F0")
    private val corBooleano = Color.parseColor("#8AB4F8")
    private val corOperador = Color.parseColor("#E6E6E6")

    private val palavrasChave = listOf(
        "se", "senao", "enquanto", "faca", "para", "cada", "em", "escolha",
        "caso", "casocontrario", "pare", "continue", "retorne", "altere",
        "estrutura", "funcao", "inicio", "inclua", "const",
        "enumere", "adie", "implemente", "oculte", "falivel", "falhe", "tente",
        "lista", "conserve", "teste", "confirme", "exige", "garante", "tipo"
    )
    private val tipos = listOf(
        "inteiro", "real", "duplo", "texto", "caractere", "logico", "vazio", "tempo", "octeto"
    )
    private val modificadoresTipo = listOf("longo", "curto", "positivo")
    private val booleanos = listOf("verdadeiro", "falso", "V", "F")

    private val palavrasControle = setOf(
        "se", "senao", "enquanto", "faca", "para", "escolha", "retorne"
    )

    private var atualizando = false
    private var comprimentoAntes = 0

    // Verificação ao vivo (debounce)
    private var idVerificacao = 0

    companion object {
        private const val DEBOUNCE_MS = 800L
    }

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
        comprimentoAntes = s?.length ?: 0
    }
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

    override fun afterTextChanged(editable: Editable) {
        if (atualizando) return
        atualizando = true
        try {
            val inseriu = editable.length > comprimentoAntes
            if (inseriu) {
                autoDedentChave(editable)
                autoIndentEnter(editable)
            }
            editor.marcarDesatualizado()
            if (ehYaml()) {
                aplicarRealceYaml(editable)
            } else {
                aplicarRealce(editable)
                agendarVerificacao(editable.toString())
            }
            editor.atualizarCalha()
        } finally {
            atualizando = false
        }
    }

    /**
     * Agenda uma verificação 800ms depois da última tecla. Se o utilizador
     * continuar a escrever, o pedido anterior é descartado. Assim o Parser e
     * o Validador não correm a cada tecla, só quando o utilizador para.
     */
    private fun agendarVerificacao(texto: String) {
        val verificar = aoVerificar ?: return
        idVerificacao++
        val meuId = idVerificacao
        thread(isDaemon = true) {
            try {
                Thread.sleep(DEBOUNCE_MS)
            } catch (e: InterruptedException) {
                return@thread
            }
            if (meuId != idVerificacao) return@thread
            try {
                verificar(texto)
            } catch (e: Exception) {
                // Sem rede, parser a meio, etc: ignora silenciosamente
            }
        }
    }

    private fun autoIndentEnter(editable: Editable) {
        val cursor = editor.selectionStart
        if (cursor < 1 || cursor > editable.length) return
        if (editable[cursor - 1] != '\n') return

        var inicioLinhaAnterior = cursor - 1
        while (inicioLinhaAnterior > 0 && editable[inicioLinhaAnterior - 1] != '\n') inicioLinhaAnterior--
        val linhaAnterior = editable.substring(inicioLinhaAnterior, cursor - 1)
        val indentAtual = Regex("^[ ]*").find(linhaAnterior)?.value ?: ""

        var indentNova = indentAtual
        if (linhaAnterior.trimEnd().endsWith("{")) indentNova += "    "

        if (indentNova.isNotEmpty()) {
            editable.insert(cursor, indentNova)
            editor.setSelection(cursor + indentNova.length)
        }
    }

    private fun autoDedentChave(editable: Editable) {
        val cursor = editor.selectionStart
        if (cursor < 1 || cursor > editable.length) return
        if (editable[cursor - 1] != '}') return

        var inicioLinha = cursor - 1
        while (inicioLinha > 0 && editable[inicioLinha - 1] != '\n') inicioLinha--
        val antesDaChave = editable.substring(inicioLinha, cursor - 1)
        if (antesDaChave.isNotEmpty() && antesDaChave.isBlank()) {
            val remover = minOf(4, antesDaChave.length)
            editable.delete(inicioLinha, inicioLinha + remover)
            editor.setSelection(cursor - remover)
        }
    }

    // Negrito em todo o codigo (independente do tipo de letra definido no MainActivity)
    private fun aplicarNegrito(editable: Editable) {
        editable.getSpans(0, editable.length, StyleSpan::class.java).forEach { editable.removeSpan(it) }
        if (editable.isNotEmpty()) editable.setSpan(StyleSpan(Typeface.BOLD), 0, editable.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }

    private fun aplicarRealceYaml(editable: Editable) {
        aplicarNegrito(editable)
        val texto = editable.toString()
        editable.getSpans(0, editable.length, ForegroundColorSpan::class.java).forEach {
            editable.removeSpan(it)
        }
        Regex("^[ \\t]*([A-Za-z_][A-Za-z0-9_]*)[ \\t]*:[ \\t]*([^#\\r\\n]*)", RegexOption.MULTILINE).findAll(texto).forEach { m ->
            val k = m.groups[1]!!.range
            editable.setSpan(ForegroundColorSpan(corConstante), k.first, k.last + 1, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
            val v = m.groups[2]!!
            if (v.value.isNotBlank()) {
                val cor = if (Regex("^[0-9][0-9.]*\\s*$").matches(v.value)) corNumero else corTexto
                editable.setSpan(ForegroundColorSpan(cor), v.range.first, v.range.last + 1, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        Regex("#.*").findAll(texto).forEach { m ->
            editable.setSpan(ForegroundColorSpan(corComentario), m.range.first, m.range.last + 1, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    // -------------------------------------------------------------
    // Corpo de 'componente(...) { ... }' (biblioteca interface)
    //
    // O corpo e HTML/CSS cru, nao codigo. Este mapa segue as mesmas regras do Lexer
    // (RegrasCorpo): <style> opaco, {valor}, blocos de controlo (se/para/enquanto/senao
    // so no inicio da linha), \{ e \}. 'bruto' marca o que e HTML/CSS: o realce de
    // codigo nao toca nessas posicoes; o resto (valores e cabecalhos de controlo)
    // continua a ser pintado como codigo.
    // -------------------------------------------------------------

    private class MapaCorpos(
        val bruto: BooleanArray,
        val estilos: List<IntRange>,
        val chavesValor: List<Int>,
        val temCorpos: Boolean
    )

    private val regexInicioComponente = Regex("""\bcomponente\s*\(""")
    private val regexTag = Regex("""</?[A-Za-z][^<>]*>""")
    private val regexNomeTag = Regex("""^</?[A-Za-z][A-Za-z0-9-]*""")
    private val regexAtributo = Regex("""([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)""")
    private val regexComentarioHtml = Regex("""<!--[\s\S]*?-->""")
    private val regexComentarioCss = Regex("""/\*[\s\S]*?\*/""")
    private val regexRegraCss = Regex("""([^{}]+)\{([^{}]*)\}""")
    private val regexDeclaracao = Regex("""([-a-zA-Z]+)\s*:\s*([^;]*)""")
    private val regexNumeroCss = Regex("""#[0-9a-fA-F]{3,8}|-?\d+(?:\.\d+)?[a-zA-Z%]*""")
    private val regexAbreStyle = Regex("""^<style[^>]*>""", RegexOption.IGNORE_CASE)
    private val regexFechaStyle = Regex("""</style\s*>\s*$""", RegexOption.IGNORE_CASE)

    /** Posicao do '{' que abre o corpo, se 'componente' '(' ... ')' '{' (mesma regra do Lexer); senao -1. */
    private fun chaveDoCorpo(f: String, abre: Int): Int {
        var p = abre
        var prof = 0
        while (p < f.length) {
            val ch = f[p]
            if (ch == '"') {
                p++
                while (p < f.length && f[p] != '"') {
                    if (f[p] == '\\') p++
                    p++
                }
            } else if (ch == '(') {
                prof++
            } else if (ch == ')') {
                prof--
                if (prof == 0) { p++; break }
            }
            p++
        }
        if (prof != 0) return -1
        while (p < f.length && f[p].isWhitespace()) p++
        return if (p < f.length && f[p] == '{') p else -1
    }

    private fun mapearCorpos(texto: String): MapaCorpos {
        val bruto = BooleanArray(texto.length)
        val estilos = ArrayList<IntRange>()
        val chavesValor = ArrayList<Int>()
        var temCorpos = false

        var busca = 0
        while (busca < texto.length) {
            val m = regexInicioComponente.find(texto, busca) ?: break
            val abreParen = m.range.last
            val chave = chaveDoCorpo(texto, abreParen)
            if (chave < 0) { busca = m.range.last + 1; continue }
            temCorpos = true

            var p = chave + 1
            val pilha = ArrayList<Char>()      // 'C' = controlo, 'V' = valor
            val posicoes = ArrayList<Int>()    // posicao de cada '{' aberto
            var segmento = StringBuilder()
            var segInicio = p
            var fechou = false

            while (p < texto.length) {
                val c = texto[p]
                val topo = pilha.lastOrNull()
                val modoBruto = topo == null || topo == 'C'
                when {
                    c == '\\' && p + 1 < texto.length && (texto[p + 1] == '{' || texto[p + 1] == '}') -> {
                        if (modoBruto) { bruto[p] = true; bruto[p + 1] = true }
                        segmento.append("  ")
                        p += 2
                    }
                    c == '<' && RegrasCorpo.comecaTag(texto, p, "<style") -> {
                        val fim = RegrasCorpo.fimDoStyle(texto, p)
                        val limite = if (fim < 0) texto.length else fim
                        for (i in p until limite) bruto[i] = true
                        if (limite > p) estilos.add(p until limite)
                        p = limite
                        segmento = StringBuilder()
                        segInicio = p
                    }
                    c == '{' -> {
                        val ehControle = RegrasCorpo.CONTROLE.matches(segmento.toString())
                        if (ehControle) for (i in segInicio until p) bruto[i] = false
                        pilha.add(if (ehControle) 'C' else 'V')
                        posicoes.add(p)
                        segmento = StringBuilder()
                        p++
                        segInicio = p
                    }
                    c == '}' -> {
                        if (pilha.isEmpty()) { fechou = true; break }
                        val tipo = pilha.removeAt(pilha.size - 1)
                        val abriu = posicoes.removeAt(posicoes.size - 1)
                        if (tipo == 'V') { chavesValor.add(abriu); chavesValor.add(p) }
                        segmento = StringBuilder()
                        p++
                        segInicio = p
                    }
                    c == '\n' -> {
                        if (modoBruto) bruto[p] = true
                        segmento = StringBuilder()
                        p++
                        segInicio = p
                    }
                    (c == '"' || c == '\'') && topo == 'V' -> {
                        // texto entre aspas dentro de um valor: pode ter '}' la dentro
                        p++
                        while (p < texto.length && texto[p] != c && texto[p] != '\n') {
                            if (texto[p] == '\\') p++
                            if (p < texto.length) p++
                        }
                        if (p < texto.length && texto[p] == c) p++
                    }
                    else -> {
                        if (modoBruto) bruto[p] = true
                        segmento.append(c)
                        p++
                    }
                }
            }
            busca = if (fechou) p + 1 else texto.length
        }
        return MapaCorpos(bruto, estilos, chavesValor, temCorpos)
    }

    /** Pinta HTML (tags, atributos, comentarios) e CSS (seletores, propriedades, valores) dos corpos. */
    private fun realcarCorpos(editable: Editable, texto: String, mapa: MapaCorpos) {
        fun pintarAbs(a: Int, bExcl: Int, cor: Int) {
            if (bExcl > a) editable.setSpan(ForegroundColorSpan(cor), a, bExcl, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        // So as partes cruas: os {valores} dentro de um atributo ficam para o realce de codigo
        fun pintarBruto(a: Int, bExcl: Int, cor: Int) {
            var i = a
            while (i < bExcl) {
                if (i >= mapa.bruto.size || !mapa.bruto[i]) { i++; continue }
                var j = i
                while (j < bExcl && j < mapa.bruto.size && mapa.bruto[j]) j++
                pintarAbs(i, j, cor)
                i = j
            }
        }
        fun emEstilo(i: Int) = mapa.estilos.any { i in it }

        // HTML fora dos <style>
        for (m in regexTag.findAll(texto)) {
            val ini = m.range.first
            if (ini >= mapa.bruto.size || !mapa.bruto[ini] || emEstilo(ini)) continue
            val fimEx = m.range.last + 1
            val nome = regexNomeTag.find(m.value) ?: continue
            pintarBruto(ini, ini + nome.value.length, corTipo)
            for (a in regexAtributo.findAll(m.value, nome.value.length)) {
                val g1 = a.groups[1]!!.range
                val g2 = a.groups[2]!!.range
                pintarBruto(ini + g1.first, ini + g1.last + 1, corConstante)
                pintarBruto(ini + g2.first, ini + g2.last + 1, corTexto)
            }
            val fecho = if (m.value.endsWith("/>")) 2 else 1
            pintarBruto(fimEx - fecho, fimEx, corTipo)
        }
        for (m in regexComentarioHtml.findAll(texto)) {
            val ini = m.range.first
            if (ini < mapa.bruto.size && mapa.bruto[ini] && !emEstilo(ini)) {
                pintarBruto(ini, m.range.last + 1, corComentario)
            }
        }

        // CSS dentro dos <style>
        for (r in mapa.estilos) {
            val a0 = r.first
            val b0 = r.last + 1
            val bloco = texto.substring(a0, b0)
            val abre = regexAbreStyle.find(bloco)
            val fecha = regexFechaStyle.find(bloco)
            val cssIni = a0 + (abre?.value?.length ?: 0)
            val cssFim = if (fecha != null) a0 + fecha.range.first else b0
            if (abre != null) pintarAbs(a0, a0 + abre.value.length, corTipo)
            if (fecha != null) pintarAbs(a0 + fecha.range.first, b0, corTipo)
            if (cssFim <= cssIni) continue

            val css = texto.substring(cssIni, cssFim)
            for (regra in regexRegraCss.findAll(css)) {
                val sel = regra.groups[1]!!.range
                pintarAbs(cssIni + sel.first, cssIni + sel.last + 1, corFuncao)
                val decls = regra.groups[2]!!
                val baseDecl = cssIni + decls.range.first
                for (d in regexDeclaracao.findAll(decls.value)) {
                    val nome = d.groups[1]!!.range
                    val valor = d.groups[2]!!
                    pintarAbs(baseDecl + nome.first, baseDecl + nome.last + 1, corConstante)
                    if (valor.value.isNotEmpty()) {
                        val baseValor = baseDecl + valor.range.first
                        pintarAbs(baseValor, baseValor + valor.value.length, corTexto)
                        for (n in regexNumeroCss.findAll(valor.value)) {
                            pintarAbs(baseValor + n.range.first, baseValor + n.range.last + 1, corNumero)
                        }
                    }
                }
            }
            for (c in regexComentarioCss.findAll(css)) {
                pintarAbs(cssIni + c.range.first, cssIni + c.range.last + 1, corComentario)
            }
        }

        // Chavetas dos {valores}
        for (i in mapa.chavesValor) pintarAbs(i, i + 1, corConstante)
    }

    private fun aplicarRealce(editable: Editable) {
        aplicarNegrito(editable)
        val texto = editable.toString()
        editable.getSpans(0, editable.length, ForegroundColorSpan::class.java).forEach {
            editable.removeSpan(it)
        }

        // Corpos de 'componente': HTML/CSS primeiro, depois o codigo (que ignora o que e cru)
        val mapa = mapearCorpos(texto)
        if (mapa.temCorpos) realcarCorpos(editable, texto, mapa)
        fun ehBruto(i: Int): Boolean = i >= 0 && i < mapa.bruto.size && mapa.bruto[i]

        fun pintar(regex: Regex, cor: Int) {
            regex.findAll(texto).forEach { m ->
                if (!ehBruto(m.range.first)) {
                    editable.setSpan(ForegroundColorSpan(cor), m.range.first, m.range.last + 1, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }

        pintar(Regex("\\b\\d+(\\.\\d+)?\\b"), corNumero)
        pintar(Regex("\\b(${palavrasChave.joinToString("|")})\\b"), corPalavraChave)
        pintar(Regex("\\b(${tipos.joinToString("|")})\\b"), corTipo)
        pintar(Regex("\\b(${modificadoresTipo.joinToString("|")})\\b"), corModificador)
        pintar(Regex("\\b(${booleanos.joinToString("|")})\\b"), corBooleano)
        pintar(Regex("\\b(PI|E)\\b"), corConstante)
        pintar(Regex("(\\+\\+|--|[+\\-*/%]=?|==|!=|>=|<=|&&|\\|\\||[!><=])"), corOperador)

        Regex("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\s*(?=\\()").findAll(texto).forEach { m ->
            val nome = m.groupValues[1]
            val faixa = m.groups[1]!!.range
            if (nome !in palavrasControle && !ehBruto(faixa.first)) {
                editable.setSpan(ForegroundColorSpan(corFuncao), faixa.first, faixa.last + 1, Editable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        pintar(Regex("'([^'\\\\]|\\\\.)'"), corTexto)
        pintar(Regex("\"([^\"\\\\]|\\\\.)*\""), corTexto)
        pintar(Regex("//.*"), corComentario)
        pintar(Regex("/\\*[\\s\\S]*?\\*/"), corComentario)
    }
}
