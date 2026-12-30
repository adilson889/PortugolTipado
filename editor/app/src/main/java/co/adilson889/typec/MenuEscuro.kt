package co.adilson889.typec

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

class ItemMenu(val nome: String, val aoClicar: () -> Unit)

/**
 * Menu escuro proprio, no lugar dos menus nativos (que alguns telemoveis
 * desenham sempre a branco). Vertical como no PC, ou em linha no telemovel.
 */
object MenuEscuro {

    private val COR_FUNDO_MENU = Color.parseColor("#0B1220")
    private val COR_BORDA_MENU = Color.parseColor("#26344D")
    private val COR_TEXTO_MENU = Color.parseColor("#E6E6E6")
    private val COR_TOQUE_MENU = Color.parseColor("#12324F")

    fun criar(contexto: Context, itens: List<ItemMenu>, vertical: Boolean): PopupWindow {
        val d = contexto.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val caixa = LinearLayout(contexto).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = GradientDrawable().apply {
                setColor(COR_FUNDO_MENU)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), COR_BORDA_MENU)
            }
        }
        val janela = PopupWindow(
            caixa,
            if (vertical) dp(210) else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        )
        // Fecha ao tocar fora, sem tirar o foco (selecao e teclado ficam)
        janela.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        janela.isOutsideTouchable = true
        janela.elevation = dp(8).toFloat()

        itens.forEach { item ->
            val linha = TextView(contexto).apply {
                text = item.nome
                textSize = 13f
                setTextColor(COR_TEXTO_MENU)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(if (vertical) 14 else 10), 0, dp(if (vertical) 14 else 10), 0)
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(COR_TOQUE_MENU))
                    addState(intArrayOf(android.R.attr.state_hovered), ColorDrawable(COR_TOQUE_MENU))
                    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
                }
                isClickable = true
                setOnClickListener {
                    item.aoClicar()
                    if (item.nome != "Selecionar tudo") janela.dismiss()
                }
            }
            val largura = if (vertical) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
            caixa.addView(linha, LinearLayout.LayoutParams(largura, dp(if (vertical) 34 else 42)))
        }
        return janela
    }

    /** Mostra junto ao ponto (x, y) da janela, sem sair do ecra. */
    fun mostrar(janela: PopupWindow, ancora: View, x: Int, y: Int) {
        val conteudo = janela.contentView
        conteudo.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val largura = if (janela.width > 0) janela.width else conteudo.measuredWidth
        val altura = conteudo.measuredHeight
        val px = x.coerceIn(0, maxOf(0, ancora.rootView.width - largura))
        val py = y.coerceIn(0, maxOf(0, ancora.rootView.height - altura))
        if (janela.isShowing) janela.update(px, py, -1, -1)
        else janela.showAtLocation(ancora, Gravity.NO_GRAVITY, px, py)
    }
}
