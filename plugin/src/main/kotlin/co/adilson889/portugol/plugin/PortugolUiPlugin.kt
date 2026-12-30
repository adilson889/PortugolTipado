package co.adilson889.portugol.plugin

import dev.ide.plugin.ui.EditorLanguage
import dev.ide.plugin.ui.FileIcon
import dev.ide.plugin.ui.SyntaxStyle
import dev.ide.plugin.ui.UiPlugin
import dev.ide.plugin.ui.UiRegistration

class PortugolUiPlugin : UiPlugin {
    override val id = "co.adilson889.portugol"

    override fun contribute(ui: UiRegistration) {
        ui.editorLanguage(
            EditorLanguage(
                id = LINGUAGEM,
                suffixes = SUFIXOS,
                syntax = SyntaxStyle.C_FAMILY,
                keywords = PALAVRAS,
                lineComment = "//",
                blockCommentOpen = "/*",
                blockCommentClose = "*" + "/",
                directivePrefix = "#",
            )
        )
        ui.fileIcon(FileIcon("portugol.file", SUFIXOS, badge = "PT", color = 0xFF3FB950))
    }

    private companion object {
        val PALAVRAS = (
            "inteiro real duplo texto caractere logico vazio tempo longo curto positivo octeto " +
                "inicio inclua funcao retorne altere estrutura const se senao enquanto faca para cada em " +
                "pare continue escolha caso casocontrario escreva leia verdadeiro falso " +
                "enumere adie implemente oculte falivel falhe tente teste confirme lista conserve exige garante interprete_inteiro interprete_decimal conte_caracteres utf8_valido"
            ).split(" ").toSet()
    }
}
