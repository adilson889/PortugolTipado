package co.adilson889.portugol.plugin

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

class PluginInfoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            setPadding(48, 48, 48, 48)
            text = "PortugolTipado\n\nPlugin para o CodeAssist.\n\nAbra o CodeAssist e active-o em Definições e ferramentas > Plugins."
        })
    }
}
