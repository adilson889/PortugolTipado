package co.adilson889.typec

import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Um editor do ecrã dividido e o ficheiro que tem aberto. */
class Painel(val editor: CodeEditor) {
    var ficheiro: String? = null
    val caixa = FrameLayout(editor.context).apply {
        addView(editor, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

/**
 * Dispõe os painéis em linhas e colunas, com divisores que se arrastam.
 * Os painéis escondidos guardam-se para voltarem com o mesmo conteúdo.
 */
class PaineisEditor(context: Context, private val criar: () -> Painel) : LinearLayout(context) {

    val paineis = ArrayList<Painel>()
    var ativo: Painel
        private set

    private var visiveis = 1

    init {
        orientation = VERTICAL
        ativo = criar()
        paineis.add(ativo)
        dividir(1, 1)
    }

    fun visivel(p: Painel) = paineis.indexOf(p) < visiveis

    fun marcar(p: Painel) {
        ativo = p
        val margem = if (visiveis > 1) context.dpPx(1) else 0
        paineis.forEach {
            it.caixa.setPadding(margem, margem, margem, margem)
            it.caixa.setBackgroundColor(if (visiveis > 1 && it === p) Color.parseColor("#007ACC") else Color.TRANSPARENT)
        }
    }

    /** Cria os painéis que faltarem; devolve os novos. */
    fun dividir(linhas: Int, colunas: Int): List<Painel> {
        val novos = ArrayList<Painel>()
        visiveis = linhas * colunas
        while (paineis.size < visiveis) {
            val p = criar()
            paineis.add(p)
            novos.add(p)
        }
        paineis.forEach { (it.caixa.parent as? ViewGroup)?.removeView(it.caixa) }
        removeAllViews()
        var i = 0
        for (l in 0 until linhas) {
            val fila = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (c in 0 until colunas) {
                if (c > 0) fila.addView(divisor(fila, true), LayoutParams(context.dpPx(8), LayoutParams.MATCH_PARENT))
                fila.addView(paineis[i++].caixa, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            }
            if (l > 0) addView(divisor(this, false), LayoutParams(LayoutParams.MATCH_PARENT, context.dpPx(8)))
            addView(fila, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        marcar(ativo)
        return novos
    }

    /** Barra entre duas partes de [pai]; arrastar muda o peso de cada uma. */
    private fun divisor(pai: LinearLayout, vertical: Boolean) = View(context).apply {
        setBackgroundColor(Color.parseColor("#3C3C3C"))
        setOnTouchListener { v, evento ->
            if (evento.actionMasked == MotionEvent.ACTION_MOVE) {
                val origem = IntArray(2)
                pai.getLocationOnScreen(origem)
                val parte = if (vertical) (evento.rawX - origem[0]) / pai.width
                else (evento.rawY - origem[1]) / pai.height
                val limitada = parte.coerceIn(0.15f, 0.85f)
                val i = pai.indexOfChild(v)
                peso(pai.getChildAt(i - 1), limitada)
                peso(pai.getChildAt(i + 1), 1f - limitada)
            }
            true
        }
    }

    private fun peso(vista: View, valor: Float) {
        val p = vista.layoutParams as LayoutParams
        p.weight = valor
        vista.layoutParams = p
    }
}
