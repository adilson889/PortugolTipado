package co.adilson889.portugol.plugin

import dev.ide.analysis.DIAGNOSTIC_PROVIDER_EP
import dev.ide.build.RUN_TASK_PROVIDER_EP
import dev.ide.lang.FILE_TYPE_EP
import dev.ide.lang.FileTypeMapping
import dev.ide.lang.LANGUAGE_BACKEND_EP
import dev.ide.lang.LanguageId
import dev.ide.plugin.Plugin
import dev.ide.plugin.PluginRegistration

const val LINGUAGEM = "portugol"
val SUFIXOS = listOf(".port")

class PortugolPlugin : Plugin {
    override fun register(reg: PluginRegistration) {
        reg.register(FILE_TYPE_EP, FileTypeMapping(SUFIXOS, LanguageId(LINGUAGEM)))
        reg.register(LANGUAGE_BACKEND_EP, PortugolBackend())
        reg.register(DIAGNOSTIC_PROVIDER_EP, PortugolDiagnosticos())
        reg.register(RUN_TASK_PROVIDER_EP, PortugolExecucao())
    }
}
