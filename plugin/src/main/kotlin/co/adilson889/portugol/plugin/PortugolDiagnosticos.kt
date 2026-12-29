package co.adilson889.portugol.plugin

import co.adilson889.typec.erros.ErroTypeC
import co.adilson889.typec.lexer.tokenizarFonte
import co.adilson889.typec.modulos.Resolvedor
import co.adilson889.typec.parser.Parser
import co.adilson889.typec.validador.Validador
import dev.ide.analysis.AnalysisTarget
import dev.ide.analysis.Diagnostic
import dev.ide.analysis.DiagnosticProvider
import dev.ide.analysis.DiagnosticSource
import dev.ide.lang.LanguageId
import dev.ide.lang.dom.Severity
import dev.ide.lang.dom.TextRange
import java.io.File

class PortugolDiagnosticos : DiagnosticProvider {
    override val id = "portugol.validador"
    override val languages = setOf(LanguageId(LINGUAGEM))

    override suspend fun diagnose(target: AnalysisTarget): List<Diagnostic> {
        val texto = target.parsed.text().toString()
        return erros(texto, File(target.file.path)).map { erro ->
            Diagnostic(
                range = linha(texto, erro.linha),
                severity = Severity.ERROR,
                message = erro.sugestao?.let { "${erro.mensagem}\nSugestão: $it" } ?: erro.mensagem,
                source = DiagnosticSource.Compiler,
                code = null,
            )
        }
    }

    private fun erros(texto: String, ficheiro: File): List<ErroTypeC> = try {
        val parse = Parser(tokenizarFonte(texto), texto, ficheiro.name).parsearTolerante()
        if (parse.erros.isNotEmpty()) {
            parse.erros
        } else {
            val resolucao = Resolvedor(File(ficheiro.absoluteFile.parentFile, "pacotes"))
                .resolver(parse.programa, texto, ficheiro)
            Validador(texto).validarTodos(resolucao.programa, resolucao.modulos)
        }
    } catch (e: ErroTypeC) {
        listOf(e)
    } catch (e: Exception) {
        listOf(ErroTypeC(e.message ?: "erro desconhecido", 1, ""))
    }

    private fun linha(texto: String, numero: Int): TextRange {
        var inicio = 0
        repeat(numero - 1) {
            val fim = texto.indexOf('\n', inicio)
            if (fim >= 0) inicio = fim + 1
        }
        while (inicio < texto.length && (texto[inicio] == ' ' || texto[inicio] == '\t')) inicio++
        val fim = texto.indexOf('\n', inicio).let { if (it < 0) texto.length else it }
        return TextRange(inicio, fim.coerceAtLeast((inicio + 1).coerceAtMost(texto.length)))
    }
}
