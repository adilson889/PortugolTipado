@file:Suppress("DEPRECATION")

package co.adilson889.typec

import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Edge-to-edge em tema preto. A [raiz] recebe o espaco das barras, do recorte
 * e do teclado como padding, para nada ficar tapado.
 */
fun bordaABorda(window: Window, raiz: View) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    window.statusBarColor = Color.TRANSPARENT
    window.navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= 29) {
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
    }
    if (Build.VERSION.SDK_INT >= 28) {
        val atributos = window.attributes
        atributos.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.attributes = atributos
    }
    val barras = WindowCompat.getInsetsController(window, window.decorView)
    barras.isAppearanceLightStatusBars = false
    barras.isAppearanceLightNavigationBars = false

    val teclado = WindowInsetsCompat.Type.ime()
    var aAnimar = false

    fun aplicar(v: View, insets: WindowInsetsCompat) {
        val area = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                teclado
        )
        v.setPadding(area.left, area.top, area.right, area.bottom)
    }

    ViewCompat.setOnApplyWindowInsetsListener(raiz) { v, insets ->
        if (!aAnimar) aplicar(v, insets)
        WindowInsetsCompat.CONSUMED
    }

    // o espaço acompanha o teclado em vez de aparecer todo antes dele
    ViewCompat.setWindowInsetsAnimationCallback(
        raiz,
        object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
            override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                if (animation.typeMask and teclado != 0) aAnimar = true
            }

            override fun onProgress(
                insets: WindowInsetsCompat,
                runningAnimations: MutableList<WindowInsetsAnimationCompat>
            ): WindowInsetsCompat {
                if (aAnimar) aplicar(raiz, insets)
                return insets
            }

            override fun onEnd(animation: WindowInsetsAnimationCompat) {
                if (animation.typeMask and teclado != 0) {
                    aAnimar = false
                    ViewCompat.requestApplyInsets(raiz)
                }
            }
        }
    )
    ViewCompat.requestApplyInsets(raiz)
}
