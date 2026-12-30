@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package co.adilson889.typec

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.ScaleGestureDetector
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import co.adilson889.typec.CodeEditor
import co.adilson889.typec.RealceTypeC
import co.adilson889.typec.diagnostico.Diagnostico
import co.adilson889.typec.diagnostico.Gravidade
import co.adilson889.typec.diagnostico.TabelaPalavras
import co.adilson889.typec.lexer.tokenizarFonte
import co.adilson889.typec.parser.Parser
import co.adilson889.typec.transpilador.Transpilador
import java.io.File
import android.util.Base64
import android.provider.OpenableColumns
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.coroutines.startCoroutine

private enum class TipoIcone { MENU, PLAY, CODIGO, COPIAR }

private class IconeView(contexto: Context, private val tipo: TipoIcone, corIcone: Int = Color.WHITE) : View(contexto) {
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = corIcone
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2f
    }
    private val caminho = Path()

    override fun onDraw(canvas: Canvas) {
        val escala = minOf(width, height) / 24f
        canvas.save()
        canvas.translate((width - 24f * escala) / 2f, (height - 24f * escala) / 2f)
        canvas.scale(escala, escala)
        pincel.style = Paint.Style.STROKE
        caminho.reset()
        when (tipo) {
            TipoIcone.MENU -> {
                canvas.drawLine(4f, 6f, 20f, 6f, pincel)
                canvas.drawLine(4f, 12f, 20f, 12f, pincel)
                canvas.drawLine(4f, 18f, 20f, 18f, pincel)
            }
            TipoIcone.PLAY -> {
                caminho.moveTo(8f, 5f)
                caminho.lineTo(19f, 12f)
                caminho.lineTo(8f, 19f)
                caminho.close()
                pincel.style = Paint.Style.FILL_AND_STROKE
                canvas.drawPath(caminho, pincel)
            }
            TipoIcone.CODIGO -> {
                caminho.moveTo(9f, 7f)
                caminho.lineTo(4f, 12f)
                caminho.lineTo(9f, 17f)
                caminho.moveTo(15f, 7f)
                caminho.lineTo(20f, 12f)
                caminho.lineTo(15f, 17f)
                canvas.drawPath(caminho, pincel)
                canvas.drawLine(13.5f, 6f, 10.5f, 18f, pincel)
            }
            TipoIcone.COPIAR -> {
                canvas.drawRoundRect(RectF(8f, 8f, 20f, 21f), 2f, 2f, pincel)
                caminho.moveTo(5f, 15f)
                caminho.lineTo(5f, 4f)
                caminho.lineTo(15f, 4f)
                canvas.drawPath(caminho, pincel)
            }
        }
        canvas.restore()
    }
}

class MainActivity : Activity() {

    private lateinit var editor: CodeEditor
    private lateinit var paineis: PaineisEditor
    private var aDividir = false
    private lateinit var barrasSugestoes: LinearLayout
    private var tamanhoFonteEditor = 14f
    private lateinit var codigoGeradoView: TextView
    private var ultimaSaidaPreview: String = ""
    private lateinit var telaCodigo: View
    private lateinit var telaGerado: View

    private lateinit var painelLateral: LinearLayout
    private lateinit var scrimLateral: View
    private lateinit var arvoreWeb: WebView
    private var arvorePronta = false
    private var sidebarAberta = false
    private var arquivoAtual: String? = null

    // Modo desktop (paisagem): sidebar fixa a esquerda, ao lado do editor
    private var modoDesktop = false
    private var sidebarDesktopVisivel = true
    private var tecladoDesktop = false
    private lateinit var desktopUi: DesktopUi
    private lateinit var conteudoPrincipal: View
    private lateinit var divisorLateral: View
    private lateinit var cabecalhoView: View

    private lateinit var barraProblemas: BarraProblemas
    private var linhaCursor = 1
    private val chaveSemNome = "(sem nome)"

    private val corFundo = Color.parseColor("#1E1E1E")
    private val corPainel = Color.parseColor("#1E1E1E")
    private val corTexto = Color.parseColor("#E6E6E6")
    private val fonteCodigo: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val corRoxo = Color.parseColor("#6200EE")
    private val corVerde = Color.parseColor("#2EA043")
    private val corInativo = Color.parseColor("#21262D")

    // Tema escuro: cinzentos (barras #2D2D30, sidebar #252526, editor #1E1E1E)
    private val corClaro = Color.parseColor("#2D2D30")
    private val corGaveta = Color.parseColor("#252526")
    private val corTextoClaro = Color.parseColor("#E6E6E6")
    private val corIconeClaro = Color.parseColor("#C4C7C5")
    private val corAzul = Color.parseColor("#8AB4F8")
    private val corAzulClaro = Color.parseColor("#12324F")
    private val corIconeSobreAzul = Color.parseColor("#D3E3FD")

    private var abaAtual = 0

    companion object {
        private val EXTENSOES_ACEITES = Regex(
            "\\.(" +
            "port|por|typec|kt|java|html|css|cpp|py|sql|rs|rt|" +
            "antt|jsx|tsx|js|env|gitignore|kts|yaml|yml|json|md|txt|" +
            "c|h|xml|gradle|properties|csv|htm|xhtml|scss|sass|less|ts|" +
            "mts|cts|mjs|cjs|vue|svelte|astro|php|rb|go|swift|scala|" +
            "sc|cs|fs|fsx|vb|lua|pl|pm|r|jl|dart|ex|" +
            "exs|erl|hrl|clj|cljs|edn|hs|lhs|ml|mli|elm|nim|" +
            "cr|zig|d|pas|asm|s|nasm|cu|cuh|hpp|hh|hxx|" +
            "m|mm|sol|graphql|gql|proto|prisma|wasm|wat|ipynb|toml|ini|" +
            "cfg|conf|config|log|lock|gitattributes|gitmodules|editorconfig|npmrc|dockerignore|prettierrc|eslintrc|" +
            "sh|bash|zsh|fish|bat|cmd|ps1|psm1|vbs|png|jpg|jpeg|" +
            "gif|webp|svg|ico|bmp|avif|tif|tiff|heic|mp3|wav|ogg|" +
            "oga|flac|aac|m4a|opus|mp4|mov|avi|mkv|webm|m4v|3gp|" +
            "pdf|doc|docx|xls|xlsx|ppt|pptx|odt|ods|odp|rtf|epub|" +
            "tex|bib|rst|adoc|org|zip|rar|7z|tar|gz|tgz|bz2|" +
            "xz|lz4|zst|jar|war|ear|apk|aab|ipa|deb|rpm|dmg|" +
            "iso|img|ttf|otf|woff|woff2|eot|db|sqlite|sqlite3|bin|exe|" +
            "dll|so|dylib|dat|bak|tmp|cache|map" +
            ")$",
            RegexOption.IGNORE_CASE
        )
        private val EXTENSOES_IMAGEM = Regex("\\.(png|jpg|jpeg|gif|webp|bmp|svg)$", RegexOption.IGNORE_CASE)
        // vão em Base64 como as imagens: lidos como texto ficariam corrompidos
        private val EXTENSOES_BINARIAS = Regex(
            "\\.(" +
            "png|jpg|jpeg|gif|webp|bmp|svg|ico|avif|tif|tiff|heic|" +
            "mp3|wav|ogg|oga|flac|aac|m4a|opus|mp4|mov|avi|mkv|" +
            "webm|m4v|3gp|pdf|doc|docx|xls|xlsx|ppt|pptx|odt|ods|" +
            "odp|epub|zip|rar|7z|tar|gz|tgz|bz2|xz|lz4|zst|" +
            "jar|war|ear|apk|aab|ipa|deb|rpm|dmg|iso|img|ttf|" +
            "otf|woff|woff2|eot|db|sqlite|sqlite3|bin|exe|dll|so|dylib|" +
            "dat|wasm|bak|tmp|cache" +
            ")$",
            RegexOption.IGNORE_CASE
        )
        private const val LIMITE_ARQUIVO = 3L * 1024 * 1024
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layoutRaiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(corClaro)
        }

        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(corClaro)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        desktopUi = DesktopUi(this) { id -> acaoDesktop(id) }
        cabecalho.addView(desktopUi.barraRetrato, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
        layoutRaiz.addView(cabecalho, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)))
        cabecalhoView = cabecalho

        val container = FrameLayout(this)
        telaCodigo = construirTelaCodigo()
        telaGerado = construirTelaGerado()
        container.addView(telaCodigo)
        container.addView(telaGerado)
        layoutRaiz.addView(container, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        layoutRaiz.viewTreeObserver.addOnGlobalLayoutListener { atualizarBarraAtalhos() }

        val raizComSidebar = construirRaizComSidebar(layoutRaiz)
        raizComSidebar.setBackgroundColor(corClaro)
        setContentView(raizComSidebar)
        bordaABorda(window, raizComSidebar)
        mostrarAba(0)
        restaurarSessao()
        // Sem isto, o teclado em paisagem ocupa o ecra inteiro
        editor.imeOptions = editor.imeOptions or
        android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or
        android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
        aplicarModo()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        aplicarModo()
        // Depois de rodar, o sistema pode voltar a mostrar as barras
        window.decorView.postDelayed({ ecraInteiro() }, 350L)
    }

    private fun sidebarFixa(): Boolean = modoDesktop && sidebarDesktopVisivel

    // Largura escolhida ao arrastar a borda (0 = automatica)
    private var larguraEscolhida = 0
    private lateinit var puxadorLateral: View
    private var menuSelecao: android.widget.PopupWindow? = null

    private fun larguraFixa(): Int {
        val ecra = resources.displayMetrics.widthPixels
        val base = if (larguraEscolhida > 0) larguraEscolhida else minOf(dp(250), (ecra * 0.3f).toInt())
        return base.coerceIn(dp(160), maxOf(dp(160), (ecra * 0.55f).toInt()))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun criarPuxador(): View {
        var inicioX = 0f
        var inicioLargura = 0
        val preferencias = getSharedPreferences("desktop", Context.MODE_PRIVATE)
        larguraEscolhida = preferencias.getInt("larguraSidebar", 0)
        return View(this).apply {
            visibility = View.GONE
            setOnTouchListener { _, evento ->
                when (evento.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        inicioX = evento.rawX
                        inicioLargura = larguraFixa()
                        divisorLateral.setBackgroundColor(corAzul)
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        larguraEscolhida = (inicioLargura + evento.rawX - inicioX).toInt().coerceAtLeast(1)
                        posicionarDesktop()
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                        larguraEscolhida = larguraFixa()
                        preferencias.edit().putInt("larguraSidebar", larguraEscolhida).apply()
                        divisorLateral.setBackgroundColor(Color.parseColor("#3C3C3C"))
                    }
                }
                true
            }
        }
    }

    // Ecra inteiro. Deslizar da borda mostra as barras por instantes.
    private fun ecraInteiro() {
        val barras = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        barras.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        barras.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        // Alguns telemoveis (MIUI) repoem a barra em paisagem: reforcar
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
        View.SYSTEM_UI_FLAG_FULLSCREEN or
        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) ecraInteiro()
    }

    private fun itensSelecao(): List<ItemMenu> = listOf(
        ItemMenu("Recortar") { editor.onTextContextMenuItem(android.R.id.cut) },
        ItemMenu("Copiar") { editor.onTextContextMenuItem(android.R.id.copy) },
        ItemMenu("Colar") { editor.onTextContextMenuItem(android.R.id.paste) },
        ItemMenu("Selecionar tudo") { editor.onTextContextMenuItem(android.R.id.selectAll) },
        ItemMenu("Comentar") { alternarComentario() }
    )

    private fun mostrarMenuSelecao() {
        editor.post {
            val desenho = editor.layout ?: return@post
            if (!editor.isAttachedToWindow) return@post
            val fim = editor.selectionEnd.coerceAtLeast(0)
            val linha = desenho.getLineForOffset(fim)
            val origem = IntArray(2)
            editor.getLocationInWindow(origem)
            val x = origem[0] + editor.totalPaddingLeft + desenho.getPrimaryHorizontal(fim).toInt() - editor.scrollX
            val topoLinha = origem[1] + editor.totalPaddingTop + desenho.getLineTop(linha) - editor.scrollY
            val baixoLinha = origem[1] + editor.totalPaddingTop + desenho.getLineBottom(linha) - editor.scrollY

            val janela = menuSelecao ?: MenuEscuro.criar(this, itensSelecao(), modoDesktop).also { menuSelecao = it }
            // Desktop: ao lado do cursor. Telemovel: acima da linha.
            if (modoDesktop) MenuEscuro.mostrar(janela, editor, x + dp(24), baixoLinha + dp(8))
            else {
                val acima = topoLinha - dp(58)
                MenuEscuro.mostrar(janela, editor, x - dp(150), if (acima > origem[1]) acima else baixoLinha + dp(40))
            }
        }
    }

    private fun fecharMenuSelecao() {
        menuSelecao?.dismiss()
        menuSelecao = null
    }

    // Esvazia o menu nativo (mantem as pegas de selecao) e mostra o nosso
    private fun instalarMenuSelecao(alvo: CodeEditor) {
        val retorno = object : android.view.ActionMode.Callback {
            override fun onCreateActionMode(modo: android.view.ActionMode, menu: android.view.Menu): Boolean {
                menu.clear()
                mostrarMenuSelecao()
                return true
            }

            override fun onPrepareActionMode(modo: android.view.ActionMode, menu: android.view.Menu): Boolean {
                menu.clear()
                mostrarMenuSelecao()
                return true
            }

            override fun onActionItemClicked(modo: android.view.ActionMode, item: android.view.MenuItem) = false

            override fun onDestroyActionMode(modo: android.view.ActionMode) {
                fecharMenuSelecao()
            }
        }
        alvo.customSelectionActionModeCallback = retorno
        alvo.customInsertionActionModeCallback = retorno
        // Botao direito do rato (tablet com rato ou touchpad)
        alvo.setOnContextClickListener {
            mostrarMenuSelecao()
            true
        }
    }

    // Coloca as molduras. Com o teclado aberto escondem-se titulo e estado.
    private fun posicionarDesktop() {
        val desktop = modoDesktop
        val molduras = desktop && !tecladoDesktop
        val topo = if (molduras) dp(34) else 0
        val baixo = if (molduras) dp(22) else 0
        val atividade = if (desktop) dp(46) else 0
        val largura = if (desktop) larguraFixa() else larguraSidebar()

        fun ajustar(vista: View, mudanca: FrameLayout.LayoutParams.() -> Unit) {
            vista.layoutParams = (vista.layoutParams as FrameLayout.LayoutParams).apply(mudanca)
        }
        ajustar(painelLateral) {
            width = largura
            leftMargin = atividade
            topMargin = topo
            bottomMargin = baixo
        }
        ajustar(conteudoPrincipal) {
            leftMargin = atividade + if (sidebarFixa()) largura + dp(1) else 0
            topMargin = topo
            bottomMargin = baixo
        }
        ajustar(divisorLateral) {
            leftMargin = atividade + largura
            topMargin = topo
            bottomMargin = baixo
        }
        ajustar(desktopUi.barraAtividade) {
            topMargin = topo
            bottomMargin = baixo
        }
        divisorLateral.visibility = if (sidebarFixa()) View.VISIBLE else View.GONE
        desktopUi.barraAtividade.visibility = if (desktop) View.VISIBLE else View.GONE
        desktopUi.barraTitulo.visibility = if (molduras) View.VISIBLE else View.GONE
        desktopUi.barraEstado.visibility = if (molduras) View.VISIBLE else View.GONE
        desktopUi.marcarExplorador(sidebarFixa())

        // No desktop nao ha abas: o codigo gerado abre pelo icone ou pelo menu Ver
        cabecalhoView.visibility = if (desktop) View.GONE else View.VISIBLE

        ajustar(puxadorLateral) {
            leftMargin = atividade + largura - dp(8)
            topMargin = topo
            bottomMargin = baixo
        }
        puxadorLateral.visibility = if (sidebarFixa()) View.VISIBLE else View.GONE

        val raio = if (desktop) 0f else dp(16).toFloat()
        (painelLateral.background as GradientDrawable).cornerRadii = floatArrayOf(0f, 0f, raio, raio, raio, raio, 0f, 0f)
        atualizarEstadoDesktop()
    }

    private fun atualizarEstadoDesktop() {
        val nome = arquivoAtual?.substringAfterLast('/') ?: "sem nome"
        if (!modoDesktop) return

        val posicao = editor.selectionEnd.coerceAtLeast(0)
        val desenho = editor.layout
        val linha = desenho?.getLineForOffset(posicao) ?: 0
        val coluna = posicao - (desenho?.getLineStart(linha) ?: 0)
        val erros = editor.diagnosticos.count { it.gravidade == Gravidade.ERRO }
        val titulo = if (abaAtual == 1) "$nome (codigo gerado)" else nome
        desktopUi.atualizar(titulo, linha + 1, coluna + 1, erros, editor.diagnosticos.size - erros)
    }

    private fun mostrarExplorador(visivel: Boolean) {
        sidebarDesktopVisivel = visivel
        aplicarModo()
    }

    private fun naArvore(funcao: String) {
        val jaVisivel = sidebarFixa() || sidebarAberta
        if (!jaVisivel) {
            if (modoDesktop) mostrarExplorador(true) else abrirSidebar()
        }
        // Ao abrir, a arvore recarrega e fecharia a pesquisa: esperar um pouco
        arvoreWeb.postDelayed({
                arvoreWeb.evaluateJavascript("window.$funcao && window.$funcao()", null)
            }, if (jaVisivel) 0L else 400L)
    }

    private fun acaoDesktop(id: String) {
        when (id) {
            "explorador" -> alternarSidebar()
            "pesquisar" -> naArvore("abrirPesquisa")
            "novo" -> naArvore("novoFicheiro")
            "pasta" -> naArvore("novaPasta")
            "importar" -> naArvore("importarFicheiros")
            "guardar" -> if (arquivoAtual == null) naArvore("guardar") else salvarArquivo()
            "desfazer" -> editor.onTextContextMenuItem(android.R.id.undo)
            "refazer" -> editor.onTextContextMenuItem(android.R.id.redo)
            "comentar" -> alternarComentario()
            "tudo" -> {
                editor.requestFocus()
                editor.selectAll()
            }
            "codigo" -> mostrarAba(0)
            "gerado" -> if (abaAtual == 1) mostrarAba(0) else {
                converter()
                mostrarAba(1)
            }
            "copiarGerado" -> {
                converter()
                copiarGerado()
            }
            "problemas" -> abrirFolhaProblemas()
            "executar" -> executar()
            "painel1" -> dividirEditor(1, 1)
            "colunas" -> dividirEditor(1, 2)
            "linhas" -> dividirEditor(2, 1)
            "grade" -> dividirEditor(2, 2)
        }
    }

    private fun aplicarModo() {
        fecharMenuSelecao()
        ecraInteiro()
        val desktop = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val mudou = desktop != modoDesktop
        modoDesktop = desktop
        if (!desktop) tecladoDesktop = false

        posicionarDesktop()
        arvoreWeb.evaluateJavascript("window.modoDesktop && window.modoDesktop($desktop)", null)

        if (desktop || mudou) {
            painelLateral.animate().cancel()
            scrimLateral.animate().cancel()
            sidebarAberta = false
            scrimLateral.visibility = View.GONE
            painelLateral.translationX = 0f
            painelLateral.visibility = if (sidebarFixa()) View.VISIBLE else View.GONE
        }
        if (sidebarFixa()) {
            salvarAutomatico()
            carregarListaArquivos(true)
        }
        atualizarBarraAtalhos()
    }

    // Antes de um toque na arvore fixa: grava o editor e passa o texto atual
    // para a arvore, para renomear/mover/duplicar nao usar conteudo antigo.
    private fun sincronizarArvore() {
        val caminho = arquivoAtual ?: return
        if (!arvorePronta || EXTENSOES_BINARIAS.containsMatchIn(caminho)) return
        if (resolver(caminho)?.isFile != true) return
        salvarAutomatico()
        arvoreWeb.evaluateJavascript(
            "window.atualizarConteudo && window.atualizarConteudo(" +
            JSONObject.quote(caminho) + "," + JSONObject.quote(editor.text.toString()) + ")", null
        )
    }

    private fun dp(valor: Int): Int = (valor * resources.displayMetrics.density).toInt()

    private fun construirRaizComSidebar(conteudo: View): View {
        val raizExterna = FrameLayout(this)
        raizExterna.addView(conteudo)

        scrimLateral = View(this).apply {
            setBackgroundColor(Color.parseColor("#66000000"))
            visibility = View.GONE
            setOnClickListener { fecharSidebar() }
        }
        raizExterna.addView(scrimLateral, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        painelLateral = construirSidebar()
        painelLateral.visibility = View.GONE
        raizExterna.addView(painelLateral, FrameLayout.LayoutParams(larguraSidebar(), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))

        conteudoPrincipal = conteudo
        divisorLateral = View(this).apply {
            setBackgroundColor(Color.parseColor("#3C3C3C"))
            visibility = View.GONE
        }
        raizExterna.addView(divisorLateral, FrameLayout.LayoutParams(dp(1), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))

        puxadorLateral = criarPuxador()
        raizExterna.addView(puxadorLateral, FrameLayout.LayoutParams(dp(16), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))

        raizExterna.addView(desktopUi.barraAtividade, FrameLayout.LayoutParams(dp(46), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))
        raizExterna.addView(desktopUi.barraTitulo, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(34), Gravity.TOP))
        raizExterna.addView(desktopUi.barraEstado, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(22), Gravity.BOTTOM))
        editor.viewTreeObserver.addOnPreDrawListener {
            atualizarEstadoDesktop()
            true
        }

        return raizExterna
    }

    private fun construirSidebar(): LinearLayout {
        val painel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(corGaveta)
                val r = dp(16).toFloat()
                cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            }
            clipToOutline = true
        }

        arvoreWeb = criarArvoreWeb()
        painel.addView(arvoreWeb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        return painel
    }

    private fun alternarSidebar() {
        if (modoDesktop) {
            sidebarDesktopVisivel = !sidebarDesktopVisivel
            aplicarModo()
        } else if (sidebarAberta) fecharSidebar() else abrirSidebar()
    }

    private fun larguraSidebar(): Int = minOf(dp(360), (resources.displayMetrics.widthPixels * 0.92f).toInt())

    private fun abrirSidebar() {
        salvarAutomatico()
        carregarListaArquivos(true)
        val largura = larguraSidebar().toFloat()
        scrimLateral.animate().cancel()
        painelLateral.animate().cancel()
        scrimLateral.alpha = 0f
        scrimLateral.visibility = View.VISIBLE
        painelLateral.visibility = View.VISIBLE
        painelLateral.translationX = -largura
        scrimLateral.animate().alpha(1f).setDuration(300).start()
        painelLateral.animate().translationX(0f).setDuration(300)
        .setInterpolator(DecelerateInterpolator(2f)).start()
        sidebarAberta = true
        atualizarBarraAtalhos()
    }

    private fun fecharSidebar() {
        val largura = larguraSidebar().toFloat()
        sidebarAberta = false
        scrimLateral.animate().cancel()
        painelLateral.animate().cancel()
        scrimLateral.animate().alpha(0f).setDuration(220).start()
        painelLateral.animate().translationX(-largura).setDuration(220)
        .setInterpolator(AccelerateInterpolator(1.5f)).withEndAction {
            if (!sidebarAberta) {
                painelLateral.visibility = View.GONE
                scrimLateral.visibility = View.GONE
            }
        }.start()
        atualizarBarraAtalhos()
    }

    private fun projeto(): String? = intent.getStringExtra("projeto")

    private fun nomeSessao() = projeto()?.let { "sessao:$it" } ?: "sessao"

    private fun pastaTypeC(): File {
        val base = File(getExternalFilesDir(null), "typec")
        val pasta = projeto()?.let { File(base, it) } ?: base
        if (!pasta.exists()) pasta.mkdirs()
        return pasta
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun criarArvoreWeb(): WebView {
        return WebView(this).apply {
            setBackgroundColor(corGaveta)
            settings.javaScriptEnabled = true
            addJavascriptInterface(PonteArvore(), "Ponte")
            setOnTouchListener { _, evento ->
                if (modoDesktop && evento.actionMasked == android.view.MotionEvent.ACTION_DOWN) sincronizarArvore()
                false
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    arvorePronta = true
                    view?.evaluateJavascript("window.modoDesktop && window.modoDesktop($modoDesktop)", null)
                    enviarEstadoArvore(true)
                }
            }
            loadUrl("file:///android_asset/editor/arvore.html")
        }
    }

    private fun resolver(caminho: String): File? {
        if (caminho.isBlank()) return null
        val raiz = pastaTypeC().canonicalFile
        val f = File(raiz, caminho).canonicalFile
        return if (f.path.startsWith(raiz.path + File.separator)) f else null
    }

    private fun carregarListaArquivos(reabrir: Boolean = false) {
        enviarEstadoArvore(reabrir)
    }

    private fun enviarEstadoArvore(reabrir: Boolean) {
        if (!arvorePronta) return
        thread(isDaemon = true) {
            val raiz = pastaTypeC()
            val ficheiros = JSONObject()
            raiz.walkTopDown()
            .filter { it.isFile && (it.name == ".keep" || (EXTENSOES_ACEITES.containsMatchIn(it.name) && (!EXTENSOES_BINARIAS.containsMatchIn(it.name) || it.length() <= LIMITE_ARQUIVO))) }
            .forEach { ficheiro ->
                val rel = ficheiro.relativeTo(raiz).invariantSeparatorsPath
                val conteudo = if (EXTENSOES_BINARIAS.containsMatchIn(ficheiro.name)) {
                    val bytes = ficheiro.readBytes()
                    Base64.encodeToString(bytes, Base64.NO_WRAP)
                } else {
                    ficheiro.readText()
                }
                ficheiros.put(rel, conteudo)
            }
            val estado = JSONObject()
            .put("ficheiros", ficheiros)
            .put("atual", arquivoAtual ?: JSONObject.NULL)
            .put("reabrir", reabrir)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    arvoreWeb.evaluateJavascript("definirEstado(" + JSONObject.quote(estado.toString()) + ")", null)
                }
            }
        }
        enviarProblemasArvore()
    }

    private fun enviarProblemasArvore() {
        if (!arvorePronta) return
        val raiz = pastaTypeC()
        val atual = arquivoAtual
        val diagAtual = editor.diagnosticos
        thread(isDaemon = true) {
            val json = JSONObject()
            raiz.walkTopDown()
            .filter { it.isFile && it.name.lowercase().let { n -> n.endsWith(".port") || n.endsWith(".por") } }
            .forEach { f ->
                val rel = f.relativeTo(raiz).invariantSeparatorsPath
                val lista = if (rel == atual) diagAtual else try { verificarTexto(f.readText()) } catch (e: Exception) { emptyList() }
                val erros = lista.count { it.gravidade == Gravidade.ERRO }
                val avisos = lista.size - erros
                if (erros + avisos > 0) json.put(rel, JSONObject().put("erros", erros).put("avisos", avisos))
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                arvoreWeb.evaluateJavascript("window.definirProblemas && window.definirProblemas(" + JSONObject.quote(json.toString()) + ")", null)
            }
        }
    }

    private fun aplicarDiffArvore(json: String) {
        val diff = try { JSONObject(json) } catch (e: Exception) { return }
        val raiz = pastaTypeC().canonicalFile
        val escrever = diff.optJSONObject("escrever")
        val apagar = diff.optJSONArray("apagar")
        val atualAntes = arquivoAtual
        val conteudoAntes = atualAntes?.let { resolver(it) }?.takeIf { it.isFile }?.readText()
        val escritos = mutableListOf<String>()

        escrever?.keys()?.forEach { k ->
            val f = resolver(k) ?: return@forEach
            f.parentFile?.mkdirs()
            val conteudo = escrever.getString(k)
            if (EXTENSOES_BINARIAS.containsMatchIn(k)) {
                val bytes = try {
                    Base64.decode(conteudo, Base64.DEFAULT)
                } catch (e: Exception) {
                    conteudo.toByteArray()
                }
                f.writeBytes(bytes)
            } else {
                f.writeText(conteudo)
            }
            escritos.add(k)
        }
        for (i in 0 until (apagar?.length() ?: 0)) {
            val f = resolver(apagar!!.getString(i)) ?: continue
            f.delete()
            var pai = f.parentFile
            while (pai != null && pai.path != raiz.path && pai.isDirectory && pai.list().isNullOrEmpty()) {
                pai.delete()
                pai = pai.parentFile
            }
        }

        if (atualAntes != null && resolver(atualAntes)?.exists() != true) {
            arquivoAtual = escritos.firstOrNull { resolver(it)?.readText() == conteudoAntes }
        }
    }

    private fun atualizarBarraAtalhos() {
        val r = Rect()
        window.decorView.getWindowVisibleDisplayFrame(r)
        val alturaJanela = window.decorView.height
        val tecladoAberto = alturaJanela > 0 && alturaJanela - r.bottom > alturaJanela * 0.15f
        if (modoDesktop && tecladoAberto != tecladoDesktop) {
            tecladoDesktop = tecladoAberto
            posicionarDesktop()
        }
    }

    private fun manterFocoNoEditor() {
        if (!editor.hasFocus()) {
            editor.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun inserirNoEditor(texto: String, recuo: Int) {
        val e = editor.text ?: return
        val ini = minOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
        val fim = maxOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
        if (recuo > 0 && fim > ini) {
            val abre = texto.substring(0, texto.length - recuo)
            val fecha = texto.substring(texto.length - recuo)
            e.insert(fim, fecha)
            e.insert(ini, abre)
            editor.setSelection(fim + abre.length + fecha.length)
        } else {
            e.replace(ini, fim, texto)
            editor.setSelection((ini + texto.length - recuo).coerceIn(0, e.length))
        }
        manterFocoNoEditor()
    }

    private fun moverCursor(delta: Int) {
        val destino = (editor.selectionEnd + delta).coerceIn(0, editor.text?.length ?: 0)
        editor.setSelection(destino)
    }

    private fun alternarComentario() {
        val e = editor.text ?: return
        val s = e.toString()
        val ini = minOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
        val fim = maxOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
        val inicioBloco = s.lastIndexOf('\n', ini - 1) + 1
        val fimBloco = s.indexOf('\n', fim).let { if (it == -1) s.length else it }
        val linhas = s.substring(inicioBloco, fimBloco).split("\n")
        val comentado = linhas.filter { it.isNotBlank() }.all { it.trimStart().startsWith("//") }
        val novo = linhas.joinToString("\n") { l ->
            if (l.isBlank()) return@joinToString l
            val recuo = l.length - l.trimStart().length
            val resto = l.substring(recuo)
            l.substring(0, recuo) + if (comentado) resto.removePrefix("//").removePrefix(" ") else "// $resto"
        }
        e.replace(inicioBloco, fimBloco, novo)
        editor.setSelection((inicioBloco + novo.length).coerceIn(0, e.length))
    }

    private fun acaoAtalho(nome: String) {
        when (nome) {
            "tab" -> inserirNoEditor("    ", 0)
            "esq" -> moverCursor(-1)
            "dir" -> moverCursor(1)
            "comentar" -> alternarComentario()
        }
        manterFocoNoEditor()
    }

    inner class PonteAtalhos {
        @JavascriptInterface
        fun inserir(texto: String, recuo: Int) {
            runOnUiThread { inserirNoEditor(texto, recuo) }
        }

        @JavascriptInterface
        fun acao(nome: String) {
            runOnUiThread { acaoAtalho(nome) }
        }
    }

    inner class PonteArvore {
        @JavascriptInterface
        fun abrirFicheiro(caminho: String) {
            runOnUiThread {
                val f = resolver(caminho)
                if (f != null && f.isFile) {
                    if (EXTENSOES_BINARIAS.containsMatchIn(f.name)) {
                        Toast.makeText(this@MainActivity, "Este ficheiro não abre no editor", Toast.LENGTH_SHORT).show()
                        return@runOnUiThread
                    }
                    val gravou = salvarAutomatico()
                    arquivoAtual = caminho
                    editor.setText(f.readText())
                    editor.limparDiagnosticos()
                    if (gravou) carregarListaArquivos(false)
                }
            }
        }

        @JavascriptInterface
        fun aplicarDiff(json: String) {
            runOnUiThread { aplicarDiffArvore(json) }
        }

        @JavascriptInterface
        fun salvar(): String {
            if (arquivoAtual == null) return "nome"
            runOnUiThread { salvarArquivo() }
            return "ok"
        }

        @JavascriptInterface
        fun salvarComo(caminho: String) {
            runOnUiThread {
                salvarArquivoComo(caminho)
                carregarListaArquivos(false)
            }
        }

        @JavascriptInterface
        fun fecharSidebar() {
            runOnUiThread { if (sidebarAberta) this@MainActivity.fecharSidebar() }
        }

        @JavascriptInterface
        fun importarDoDisco(pasta: String) {
            runOnUiThread {
                pastaImportar = pasta
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, pedidoImportar)
            }
        }
    }

    private val pedidoImportar = 2
    private var pastaImportar = ""

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pedidoImportar && resultCode == RESULT_OK && data != null) {
            importarFicheiros(data)
        }
    }

    private fun importarFicheiros(data: Intent) {
        val uris = mutableListOf<android.net.Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        } else {
            data.data?.let { uris.add(it) }
        }
        val pasta = pastaImportar
        thread(isDaemon = true) {
            var importados = 0
            var ignorados = 0
            for (uri in uris) {
                try {
                    var nome = "ficheiro"
                    var tamanho = -1L
                    contentResolver.query(uri, null, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val iNome = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val iTam = c.getColumnIndex(OpenableColumns.SIZE)
                            if (iNome >= 0) nome = c.getString(iNome) ?: nome
                            if (iTam >= 0 && !c.isNull(iTam)) tamanho = c.getLong(iTam)
                        }
                    }
                    nome = nome.replace('/', '_').replace('\\', '_').trim()
                    if (nome.isEmpty() || nome.startsWith(".") || !EXTENSOES_ACEITES.containsMatchIn(nome) || tamanho > LIMITE_ARQUIVO) {
                        ignorados++
                        continue
                    }
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes == null || bytes.size > LIMITE_ARQUIVO) {
                        ignorados++
                        continue
                    }
                    val ponto = nome.lastIndexOf('.')
                    val base = nome.substring(0, ponto)
                    val ext = nome.substring(ponto)
                    var candidato = nome
                    var n = 2
                    var destino = resolver(if (pasta.isEmpty()) candidato else "$pasta/$candidato")
                    while (destino != null && destino.exists()) {
                        candidato = "$base ($n)$ext"
                        n++
                        destino = resolver(if (pasta.isEmpty()) candidato else "$pasta/$candidato")
                    }
                    if (destino == null) {
                        ignorados++
                        continue
                    }
                    destino.parentFile?.mkdirs()
                    destino.writeBytes(bytes)
                    importados++
                } catch (e: Exception) {
                    ignorados++
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val msg = if (ignorados > 0) "Importados: $importados. Ignorados: $ignorados (extensao nao suportada ou maior que 3 MB)" else "Importados: $importados"
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                carregarListaArquivos(false)
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (sidebarAberta || sidebarFixa()) {
            arvoreWeb.evaluateJavascript("window.voltarNaArvore && window.voltarNaArvore()") { r ->
                if (r != "true") {
                    if (sidebarAberta) fecharSidebar() else super@MainActivity.onBackPressed()
                }
            }
        } else {
            super.onBackPressed()
        }
    }

    private fun salvarAutomatico(): Boolean {
        val nome = arquivoAtual ?: return false
        if (EXTENSOES_IMAGEM.containsMatchIn(nome)) return false
        val f = resolver(nome) ?: return false
        if (!f.isFile) return false
        val texto = editor.text.toString()
        if (f.readText() == texto) return false
        f.writeText(texto)
        return true
    }

    private fun salvarArquivo() {
        val nome = arquivoAtual ?: return
        val f = resolver(nome) ?: return
        f.parentFile?.mkdirs()
        val texto = editor.text.toString()
        if (EXTENSOES_IMAGEM.containsMatchIn(nome)) {
            val bytes = try {
                Base64.decode(texto, Base64.DEFAULT)
            } catch (e: Exception) {
                texto.toByteArray()
            }
            f.writeBytes(bytes)
        } else {
            f.writeText(texto)
        }
        carregarListaArquivos(false)
    }

    private fun salvarArquivoComo(caminho: String) {
        val f = resolver(caminho) ?: return
        f.parentFile?.mkdirs()
        val texto = editor.text.toString()
        if (EXTENSOES_IMAGEM.containsMatchIn(caminho)) {
            val bytes = try {
                Base64.decode(texto, Base64.DEFAULT)
            } catch (e: Exception) {
                texto.toByteArray()
            }
            f.writeBytes(bytes)
        } else {
            f.writeText(texto)
        }
        arquivoAtual = caminho
        carregarListaArquivos(false)
    }

    private fun fundoRipple(): Drawable? {
        val tv = TypedValue()
        val tema: android.content.res.Resources.Theme = getTheme()
        return if (tema.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) getDrawable(tv.resourceId) else null
    }

    private fun botaoIcone(tipo: TipoIcone, descricao: String, corFundo: Int? = null, aoClicar: () -> Unit): FrameLayout {
        val caixa = FrameLayout(this)
        caixa.contentDescription = descricao
        caixa.isClickable = true
        caixa.isFocusable = true
        caixa.setOnClickListener { aoClicar() }
        caixa.addView(IconeView(this, tipo, if (corFundo != null) corIconeSobreAzul else corIconeClaro), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        if (corFundo != null) {
            caixa.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(corFundo)
            }
            caixa.layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(dp(4), 0, dp(4), 0) }
        } else {
            caixa.foreground = fundoRipple()
            caixa.layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(3), 0, dp(3), 0) }
        }
        return caixa
    }

    private fun mostrarAba(aba: Int) {
        abaAtual = aba
        telaCodigo.visibility = if (aba == 0) View.VISIBLE else View.GONE
        telaGerado.visibility = if (aba == 1) View.VISIBLE else View.GONE
        desktopUi.marcarGerado(aba == 1)
        atualizarBarraAtalhos()
    }

    private fun criarPainel(): Painel {
        val vista = CodeEditor(this).apply {
            setTextColor(corTexto)
            setBackgroundColor(corFundo)
            textSize = 14f
            typeface = fonteCodigo
            inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            setPadding(16, 32, 32, 32)
            gravity = Gravity.TOP or Gravity.START
            isSingleLine = false
            maxLines = Integer.MAX_VALUE
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = true
            setHorizontallyScrolling(true)
            setTextIsSelectable(true)
        }
        val painel = Painel(vista)
        vista.addTextChangedListener(RealceTypeC(vista, { (if (::editor.isInitialized && vista === editor) arquivoAtual else painel.ficheiro)?.lowercase()?.let { it.endsWith(".yaml") || it.endsWith(".yml") } == true }) { texto -> verificarAoVivo(texto) })

        vista.addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
            val extraBaixo = maxOf(dp(96), (bottom - top) / 4)
            val extraDireita = maxOf(dp(96), (right - left) / 4)
            if (v.paddingBottom != extraBaixo || v.paddingRight != extraDireita) {
                v.setPadding(v.paddingLeft, v.paddingTop, extraDireita, extraBaixo)
            }
        }

        val detectorZoom = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    tamanhoFonteEditor = (tamanhoFonteEditor * detector.scaleFactor).coerceIn(3f, 30f)
                    vista.setTextSize(TypedValue.COMPLEX_UNIT_SP, tamanhoFonteEditor)
                    return true
                }
        })
        vista.setOnTouchListener { _, evento ->
            detectorZoom.onTouchEvent(evento)
            detectorZoom.isInProgress
        }
        vista.aoMudarDiagnosticos = { lista, desatualizado ->
            if (::editor.isInitialized && vista === editor) {
            barraProblemas.mostrar(lista, linhaCursor, desatualizado)
            if (!desatualizado && (sidebarAberta || sidebarFixa())) enviarProblemasArvore()
            }
        }
        vista.aoMudarLinha = { linha ->
            if (::editor.isInitialized && vista === editor) {
            linhaCursor = linha
            barraProblemas.mostrar(vista.diagnosticos, linha, vista.desatualizado)
            }
        }
        vista.aoTocarMarcador = { lista, x, yAbaixo, yAcima ->
            BalaoDiagnostico.mostrar(vista, lista, x, yAbaixo, yAcima)
        }

        vista.setTextSize(TypedValue.COMPLEX_UNIT_SP, tamanhoFonteEditor)
        vista.setOnFocusChangeListener { _, comFoco -> if (comFoco) ativarPainel(painel) }
        instalarMenuSelecao(vista)
        barrasSugestoes.addView(BarraSugestoes(this, vista), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return painel
    }

    private fun ativarPainel(novo: Painel) {
        if (!::paineis.isInitialized || aDividir || novo.editor === editor) return
        salvarAutomatico()
        paineis.ativo.ficheiro = arquivoAtual
        fecharMenuSelecao()
        BalaoDiagnostico.fechar()
        for (i in 0 until barrasSugestoes.childCount) barrasSugestoes.getChildAt(i).visibility = View.GONE
        editor = novo.editor
        arquivoAtual = novo.ficheiro
        paineis.marcar(novo)
        recarregarDoDisco()
        barraProblemas.mostrar(editor.diagnosticos, linhaCursor, editor.desatualizado)
        carregarListaArquivos(false)
    }

    /** O mesmo ficheiro pode ter mudado noutro painel ou na árvore. */
    private fun recarregarDoDisco() {
        val nome = arquivoAtual ?: return
        if (EXTENSOES_IMAGEM.containsMatchIn(nome)) return
        val f = resolver(nome)
        if (f == null || !f.isFile) {
            arquivoAtual = null
            return
        }
        val texto = f.readText()
        if (texto == editor.text.toString()) return
        editor.setText(texto)
        editor.limparDiagnosticos()
        thread(isDaemon = true) { verificarAoVivo(texto) }
    }

    private fun dividirEditor(linhas: Int, colunas: Int) {
        mostrarAba(0)
        salvarAutomatico()
        paineis.ativo.ficheiro = arquivoAtual
        aDividir = true
        val novos = paineis.dividir(linhas, colunas)
        aDividir = false
        novos.forEach { p ->
            p.ficheiro = arquivoAtual
            if (arquivoAtual != null) p.editor.setText(editor.text.toString())
        }
        if (!paineis.visivel(paineis.ativo)) ativarPainel(paineis.paineis[0])
        editor.requestFocus()
    }

    private fun construirTelaCodigo(): View {
        val tela = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        barrasSugestoes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        paineis = PaineisEditor(this) { criarPainel() }
        editor = paineis.ativo.editor
        tela.addView(paineis, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        tela.addView(barrasSugestoes, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        barraProblemas = BarraProblemas(this).apply { aoToque = { abrirFolhaProblemas() } }
        tela.addView(barraProblemas, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        return tela
    }

    private fun ehCodigoPortugol(nome: String?): Boolean {
        if (nome == null) return true
        val n = nome.lowercase()
        return n.endsWith(".port") || n.endsWith(".por")
    }

    private fun verificarAoVivo(texto: String) {
        if (!ehCodigoPortugol(arquivoAtual)) {
            runOnUiThread { editor.limparDiagnosticos() }
            return
        }
        val lista = verificarTexto(texto)
        runOnUiThread {
            if (editor.text.toString() != texto) return@runOnUiThread
            editor.definirDiagnosticos(lista)
        }
    }

    private fun verificarTexto(texto: String, chave: String? = arquivoAtual): List<Diagnostico> {
        return try {
            val tokens = tokenizarFonte(texto)
            val programa = Parser(tokens, texto).parsear()
            val modulos = carregarModulos(programa, texto, chave)
            co.adilson889.typec.validador.Validador(texto, chave ?: "main.port").validar(programa, modulos)
            TabelaPalavras.analisar(texto)
        } catch (e: co.adilson889.typec.erros.ErroTypeC) {
            diagnosticosDoErro(texto, e)
        } catch (e: Exception) {
            TabelaPalavras.analisar(texto)
        }
    }

    private fun carregarModulos(
        programa: co.adilson889.typec.ast.Programa,
        texto: String,
        chaveOrigem: String?,
        vistos: MutableSet<String> = mutableSetOf()
    ): List<co.adilson889.typec.ast.Programa> {
        if (chaveOrigem != null) vistos.add(chaveOrigem)
        val pastaOrigem = chaveOrigem?.substringBeforeLast('/', "") ?: ""
        val resultado = mutableListOf<co.adilson889.typec.ast.Programa>()
        for (inc in programa.includes) {
            if (!inc.ehArquivoLocal) continue
            val candidatos = listOf(
                if (pastaOrigem.isEmpty()) "${inc.nomeLib}.port" else "$pastaOrigem/${inc.nomeLib}.port",
                "${inc.nomeLib}.port"
            ).distinct()
            val rel = candidatos.firstOrNull { resolver(it)?.isFile == true }
            ?: throw co.adilson889.typec.validador.ErroValidacao(
                "modulo '${inc.nomeLib}' nao encontrado (esperado '${inc.nomeLib}.port' na pasta do projeto)",
                inc.linha,
                texto,
                inc.nomeLib
            )
            if (!vistos.add(rel)) continue
            val textoModulo = resolver(rel)!!.readText()
            val moduloParseado = try {
                val tokens = tokenizarFonte(textoModulo, rel)
                Parser(tokens, textoModulo, rel).parsear()
            } catch (e: co.adilson889.typec.erros.ErroTypeC) {
                throw co.adilson889.typec.validador.ErroValidacao(
                    "erro no modulo '${inc.nomeLib}' ($rel, linha ${e.linha}): ${e.mensagem}",
                    inc.linha,
                    texto,
                    inc.nomeLib
                )
            }
            resultado.addAll(carregarModulos(moduloParseado, textoModulo, rel, vistos))
            resultado.add(moduloParseado)
        }
        return resultado
    }

    private fun diagnosticosDoErro(texto: String, e: co.adilson889.typec.erros.ErroTypeC): List<Diagnostico> {
        val faixa = faixaDaPalavra(texto, e.linha, e.palavra)
        val erro = Diagnostico(e.linha, Gravidade.ERRO, e.mensagem, faixa?.first ?: -1, faixa?.second ?: -1, e.sugestao)
        val avisos = TabelaPalavras.analisar(texto).filter { erro.inicio < 0 || it.inicio != erro.inicio }
        return (listOf(erro) + avisos).sortedWith(compareBy({ it.linha }, { it.gravidade != Gravidade.ERRO }, { it.inicio }))
    }

    private fun faixaDaPalavra(texto: String, linha: Int, palavra: String?): Pair<Int, Int>? {
        if (palavra.isNullOrEmpty() || linha < 1) return null
        var inicioLinha = 0
        var n = 1
        while (n < linha) {
            val p = texto.indexOf('\n', inicioLinha)
            if (p < 0) return null
            inicioLinha = p + 1
            n++
        }
        var fimLinha = texto.indexOf('\n', inicioLinha)
        if (fimLinha < 0) fimLinha = texto.length
        val pos = texto.indexOf(palavra, inicioLinha)
        return if (pos in inicioLinha until fimLinha && pos + palavra.length <= fimLinha) Pair(pos, pos + palavra.length) else null
    }

    private fun abrirFolhaProblemas() {
        val raiz = pastaTypeC()
        val chaveAtual = arquivoAtual ?: chaveSemNome
        val diagAtual = editor.diagnosticos
        thread(isDaemon = true) {
            val mapa = LinkedHashMap<String, List<Diagnostico>>()
            if (diagAtual.isNotEmpty()) mapa[chaveAtual] = diagAtual
            raiz.walkTopDown()
            .filter { it.isFile && it.name.lowercase().let { n -> n.endsWith(".port") || n.endsWith(".por") } }
            .sortedBy { it.relativeTo(raiz).invariantSeparatorsPath.lowercase() }
            .forEach { f ->
                val rel = f.relativeTo(raiz).invariantSeparatorsPath
                if (rel == chaveAtual) return@forEach
                val lista = try { verificarTexto(f.readText(), rel) } catch (e: Exception) { emptyList() }
                if (lista.isNotEmpty()) mapa[rel] = lista
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                FolhaProblemas(this, mapa, chaveAtual) { arquivo, d -> irParaProblema(arquivo, d) }.mostrar()
            }
        }
    }

    private fun irParaProblema(arquivo: String, d: Diagnostico) {
        mostrarAba(0)
        if (arquivo != (arquivoAtual ?: chaveSemNome)) {
            val f = resolver(arquivo)
            if (f == null || !f.isFile) return
            if (arquivoAtual != null) salvarArquivo()
            val texto = f.readText()
            arquivoAtual = arquivo
            editor.setText(texto)
            editor.limparDiagnosticos()
            thread(isDaemon = true) { verificarAoVivo(texto) }
        }
        editor.post { editor.irParaLinha(d.linha, d.inicio) }
    }

    override fun onPause() {
        salvarAutomatico()
        guardarSessao()
        BalaoDiagnostico.fechar()
        super.onPause()
    }

    /** Lembra o ficheiro aberto; o texto sem nome fica guardado como rascunho. */
    private fun guardarSessao() {
        getSharedPreferences(nomeSessao(), MODE_PRIVATE).edit()
        .putString("arquivo", arquivoAtual)
        .putString("rascunho", if (arquivoAtual == null) editor.text.toString() else "")
        .apply()
    }

    private fun restaurarSessao() {
        val sessao = getSharedPreferences(nomeSessao(), MODE_PRIVATE)
        val nome = sessao.getString("arquivo", null)
        if (nome == null) {
            val rascunho = sessao.getString("rascunho", "") ?: ""
            if (rascunho.isNotEmpty()) editor.setText(rascunho)
            return
        }
        if (EXTENSOES_IMAGEM.containsMatchIn(nome)) return
        val f = resolver(nome) ?: return
        if (!f.isFile) return
        arquivoAtual = nome
        editor.setText(f.readText())
    }

    private var janelaFlutuante: co.adilson889.typec.terminal.JanelaFlutuante? = null
    private var painelCompilacao: PainelCompilacao? = null

    private fun construirTelaGerado(): View {
        codigoGeradoView = criarSaida("O codigo C gerado vai aparecer aqui.\n\nToca no icone de converter, no cabecalho.")
        return ScrollView(this).apply { addView(codigoGeradoView) }
    }

    private fun copiarGerado() {
        val gerenciador = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        gerenciador.setPrimaryClip(ClipData.newPlainText("PortugolTipado", codigoGeradoView.text.toString()))
        Toast.makeText(this, "Copiado", Toast.LENGTH_SHORT).show()
    }

    private fun criarSaida(textoInicial: String): TextView {
        return TextView(this).apply {
            setTextColor(corTexto)
            setBackgroundColor(corPainel)
            textSize = 13f
            typeface = fonteCodigo
            setPadding(32, 24, 32, 24)
            setTextIsSelectable(true)
            text = textoInicial
        }
    }

    private fun converter() {
        if (!ehCodigoPortugol(arquivoAtual)) {
            codigoGeradoView.text = "Este ficheiro nao e .port nem .por."
            return
        }
        val codigoTypeC = editor.text.toString()

        codigoGeradoView.text = try {
            val tokens = tokenizarFonte(codigoTypeC)
            val programa = Parser(tokens, codigoTypeC).parsear()
            val modulos = carregarModulos(programa, codigoTypeC, arquivoAtual)
            co.adilson889.typec.validador.Validador(codigoTypeC, arquivoAtual ?: "main.port").validar(programa, modulos)
            val codigoC = Transpilador().transpilarUnico(programa, modulos)
            editor.definirDiagnosticos(TabelaPalavras.analisar(codigoTypeC))
            codigoC
        } catch (e: co.adilson889.typec.erros.ErroTypeC) {
            editor.definirDiagnosticos(diagnosticosDoErro(codigoTypeC, e))
            e.formatar()
        } catch (e: Exception) {
            "Erro inesperado:\n${e.message}"
        }
    }

    /** Com o compilador instalado corre o C nativo; sem ele, ou com interface ou leia, usa o interpretador. */
    private fun executar() {
        val compilador = CompiladorNativo(this)
        val codigo = editor.text.toString()
        val graficos = Regex("\\binclua\\s+graficos\\b").containsMatchIn(codigo)
        val comInterface = Regex("\\binclua\\s+interface\\b").containsMatchIn(codigo)
        val le = Regex("\\bleia\\s*\\(").containsMatchIn(codigo)
        if (!ehCodigoPortugol(arquivoAtual) || comInterface || le || !compilador.disponivel()) {
            rodarPreview()
            return
        }
        val painel = painelCompilacao ?: PainelCompilacao(this) { d ->
            irParaProblema(arquivoAtual ?: chaveSemNome, d)
        }.also { painelCompilacao = it }
        if (painel.ocupado) {
            painel.abrir()
            return
        }
        converter()
        val c = codigoGeradoView.text.toString()
        if (!c.contains("int main(")) {
            painel.falharAntesDeCompilar(editor.diagnosticos, c)
            return
        }
        val avisos = editor.diagnosticos
        painel.iniciar()
        val pasta = arquivoAtual?.let { resolver(it)?.parentFile } ?: pastaTypeC()
        val execucao = if (!graficos) null else co.adilson889.typec.graficos.ExecucaoGrafica(this) { parcial ->
            runOnUiThread { painel.atualizarSaida(parcial) }
        }
        kotlin.concurrent.thread {
            val saida = runCatching {
                compilador.executar(c, pasta, execucao) { ok, mensagens ->
                    runOnUiThread { painel.compilado(ok, mensagens, avisos) }
                }
            }.getOrElse { "Erro ao compilar: ${it.message}" }
            runOnUiThread { painel.terminar(saida) }
        }
    }

    private fun rodarPreview() {
        if (!ehCodigoPortugol(arquivoAtual)) {
            Toast.makeText(this, "So se executa .port ou .por", Toast.LENGTH_SHORT).show()
            return
        }
        val codigoTypeC = editor.text.toString()

        if (janelaFlutuante == null) {
            janelaFlutuante = co.adilson889.typec.terminal.JanelaFlutuante(this)
        }
        val janela = janelaFlutuante ?: return

        janela.mostrarSaida("Executando...\n")

        rodarSuspendNaUiThread {
            val resultadoTexto = try {
                val tokens = tokenizarFonte(codigoTypeC)
                val programa = Parser(tokens, codigoTypeC).parsear()
                val modulos = carregarModulos(programa, codigoTypeC, arquivoAtual)
                co.adilson889.typec.validador.Validador(codigoTypeC, arquivoAtual ?: "main.port").validar(programa, modulos)
                val canvasGraficos = co.adilson889.typec.graficos.GraficosCanvas(this)
                val interpretador = co.adilson889.typec.interpretador.Interpretador(
                    fonteEntrada = janela,
                    aoImprimir = { saidaAteAgora -> janela.atualizarSaidaParcial(saidaAteAgora) },
                    graficos = canvasGraficos,
                    interfaceUi = canvasGraficos.interfaceUi
                )
                editor.definirDiagnosticos(TabelaPalavras.analisar(codigoTypeC))
                val resultadoExecucao = interpretador.executar(programa, modulos)
                when (val resultado = resultadoExecucao) {
                    is co.adilson889.typec.interpretador.ResultadoExecucao.Sucesso ->
                    if (resultado.saida.isEmpty()) "(o programa rodou mas nao imprimiu nada)" else resultado.saida
                    is co.adilson889.typec.interpretador.ResultadoExecucao.Erro -> {
                        editor.definirDiagnosticos(listOf(
                                Diagnostico(resultado.linha, Gravidade.ERRO, resultado.mensagem)
                        ))
                        "Erro na linha ${resultado.linha}:\n${resultado.mensagem}"
                    }
                    is co.adilson889.typec.interpretador.ResultadoExecucao.Interrompido -> {
                        val aviso = "Aviso na linha ${resultado.linha}:\n${resultado.mensagem}"
                        if (resultado.saida.isEmpty()) aviso else resultado.saida + "\n\n" + aviso
                    }
                }
            } catch (e: co.adilson889.typec.erros.ErroTypeC) {
                editor.definirDiagnosticos(diagnosticosDoErro(codigoTypeC, e))
                e.formatar()
            } catch (e: Exception) {
                "Erro inesperado:\n${e.message}"
            }

            ultimaSaidaPreview = resultadoTexto
            janela.mostrarSaida(resultadoTexto)
        }
    }

    private fun rodarSuspendNaUiThread(bloco: suspend () -> Unit) {
        bloco.startCoroutine(object : kotlin.coroutines.Continuation<Unit> {
                override val context = kotlin.coroutines.EmptyCoroutineContext
                override fun resumeWith(result: Result<Unit>) {
                    result.exceptionOrNull()?.printStackTrace()
                }
        })
    }
}
