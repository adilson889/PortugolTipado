package co.adilson889.typec

import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

class BarraSugestoes(context: Context, private val editor: EditText) : HorizontalScrollView(context), TextWatcher {

    private val linha = LinearLayout(context)

    private val palavras = (
        "se senao enquanto faca para cada em escolha caso casocontrario pare continue retorne altere " +
        "estrutura funcao inicio inclua const enumere adie implemente oculte falivel falhe tente lista " +
        "conserve teste confirme exige garante tipo inteiro real duplo texto caractere logico vazio tempo " +
        "octeto longo curto positivo verdadeiro falso escreva leia aloque libere tamanho_de acrescente " +
        "interprete_inteiro interprete_decimal conte_caracteres utf8_valido tamanho_do_ficheiro " +
        "leia_ficheiro grave_ficheiro matematica caracteres graficos"
    ).split(" ")

    private val nome = Regex("[A-Za-z_][A-Za-z0-9_]*")

    init {
        addView(linha)
        setBackgroundColor(Color.parseColor("#161B22"))
        isHorizontalScrollBarEnabled = false
        visibility = View.GONE
        editor.addTextChangedListener(this)
    }

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
    override fun afterTextChanged(s: Editable?) {
        editor.post { atualizar() }
    }

    private fun inicioDaPalavra(texto: CharSequence, cursor: Int): Int {
        var i = cursor
        while (i > 0 && (texto[i - 1].isLetterOrDigit() || texto[i - 1] == '_')) i--
        return i
    }

    private fun atualizar() {
        val texto = editor.text
        val cursor = editor.selectionStart
        linha.removeAllViews()
        visibility = View.GONE
        if (cursor < 1 || cursor != editor.selectionEnd || cursor > texto.length) return
        val prefixo = texto.substring(inicioDaPalavra(texto, cursor), cursor)
        if (prefixo.length < 2 || prefixo[0].isDigit()) return

        val doFicheiro = nome.findAll(texto).map { it.value }
        val opcoes = (palavras.asSequence() + doFicheiro)
            .filter { it != prefixo && it.startsWith(prefixo) }
            .distinct().take(12).toList()
        if (opcoes.isEmpty()) return

        val d = resources.displayMetrics.density
        for (opcao in opcoes) {
            linha.addView(TextView(context).apply {
                text = opcao
                textSize = 14f
                setTextColor(Color.parseColor("#C9D1D9"))
                setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
                setOnClickListener { escolher(opcao) }
            })
        }
        scrollTo(0, 0)
        visibility = View.VISIBLE
    }

    private fun escolher(opcao: String) {
        val cursor = editor.selectionStart
        if (cursor < 0) return
        editor.text.replace(inicioDaPalavra(editor.text, cursor), cursor, opcao)
    }
}
