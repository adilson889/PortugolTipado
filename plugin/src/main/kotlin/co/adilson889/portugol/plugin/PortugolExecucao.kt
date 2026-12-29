package co.adilson889.portugol.plugin

import co.adilson889.typec.erros.ErroTypeC
import co.adilson889.typec.interpretador.FonteEntrada
import co.adilson889.typec.interpretador.Interpretador
import co.adilson889.typec.interpretador.ResultadoExecucao
import co.adilson889.typec.lexer.tokenizarFonte
import co.adilson889.typec.modulos.Resolvedor
import co.adilson889.typec.parser.Parser
import co.adilson889.typec.transpilador.Transpilador
import co.adilson889.typec.validador.Validador
import dev.ide.build.AlwaysRun
import dev.ide.build.BuildContext
import dev.ide.build.ProgramIo
import dev.ide.build.RunAction
import dev.ide.build.RunConsole
import dev.ide.build.RunTaskProvider
import dev.ide.build.RunTaskSpec
import dev.ide.build.Task
import dev.ide.build.TaskContext
import dev.ide.build.TaskGraph
import dev.ide.build.TaskInputs
import dev.ide.build.TaskInputsImpl
import dev.ide.build.TaskName
import dev.ide.build.TaskOutputs
import dev.ide.build.TaskOutputsImpl
import dev.ide.build.TaskResult
import dev.ide.model.Module
import dev.ide.model.Project
import java.io.File

private const val PREFIXO = "portugol:"
private const val PREFIXO_C = "portugol-c:"
private const val MARCA = "/* Gerado pelo PortugolTipado */"

class PortugolExecucao : RunTaskProvider {
    override fun tasksFor(module: Module): List<RunTaskSpec> {
        val raiz = File(module.dir.path)
        val inicio = Regex("(?m)^\\s*(funcao\\s+)?inicio\\b")
        return raiz.walkTopDown().maxDepth(8)
            .onEnter { it.name != "build" && !it.name.startsWith(".") }
            .filter { it.isFile && it.extension == "port" && inicio.containsMatchIn(it.readText()) }
            .take(20)
            .flatMap {
                val caminho = it.relativeTo(raiz).path
                sequenceOf(
                    RunTaskSpec(PREFIXO + caminho, "Run ${it.name}", "run"),
                    RunTaskSpec(PREFIXO_C + caminho, "Gerar C de ${it.name}", "run"),
                )
            }
            .toList()
    }

    override fun actionFor(spec: RunTaskSpec, project: Project, module: Module, ctx: BuildContext): RunAction? {
        val gerar = spec.id.startsWith(PREFIXO_C)
        if (!gerar && !spec.id.startsWith(PREFIXO)) return null
        val ficheiro = File(module.dir.path, spec.id.removePrefix(if (gerar) PREFIXO_C else PREFIXO))
        if (!ficheiro.isFile) return null
        val consola = RunConsole(ficheiro.name)
        val tarefa: Task =
            if (gerar) GerarC(TaskName(":${module.name}:portugolC"), ficheiro, consola)
            else Executar(TaskName(":${module.name}:portugol"), ficheiro, consola)
        val grafo = object : TaskGraph {
            override val tasks: List<Task> = listOf(tarefa)
            override fun dependencies(t: Task): List<Task> = emptyList()
            override fun topologicalLevels(): List<List<Task>> = listOf(tasks)
        }
        val accao = RunAction("> ${ficheiro.name}", grafo)
        accao.console = consola
        return accao
    }
}

private class Executar(
    override val name: TaskName,
    private val ficheiro: File,
    private val consola: RunConsole,
) : Task, AlwaysRun {
    override val inputs: TaskInputs get() = TaskInputsImpl()
    override val outputs: TaskOutputs get() = TaskOutputsImpl()

    override suspend fun execute(ctx: TaskContext): TaskResult {
        val io: ProgramIo = consola.io ?: return TaskResult.Failed("Este CodeAssist não tem consola de execução.")
        io.started()
        val leitor = io.stdin?.bufferedReader()
        var escrito = 0
        fun mostrar(saida: String) {
            if (saida.length > escrito) {
                io.stdout(saida.substring(escrito))
                escrito = saida.length
            }
        }
        val falha: String? = try {
            val texto = ficheiro.readText()
            val programa = Parser(tokenizarFonte(texto), texto, ficheiro.name).parsear()
            val resolucao = Resolvedor(File(ficheiro.absoluteFile.parentFile, "pacotes"))
                .resolver(programa, texto, ficheiro)
            Validador(texto).validar(resolucao.programa, resolucao.modulos)
            if (resolucao.codigoC.isNotEmpty()) error("Este programa usa código C, que o Run não executa. Use 'Gerar C'.")
            val entrada = object : FonteEntrada {
                override suspend fun pedirValor(promptLinha: Int): String =
                    leitor?.readLine() ?: error("Faltam dados de entrada na linha $promptLinha.")
            }
            val resultado = Interpretador(fonteEntrada = entrada, aoImprimir = ::mostrar, limitePassos = 20_000_000)
                .executar(resolucao.programa, resolucao.modulos)
            when (resultado) {
                is ResultadoExecucao.Sucesso -> {
                    mostrar(resultado.saida)
                    null
                }
                is ResultadoExecucao.Erro -> "Linha ${resultado.linha}: ${resultado.mensagem}"
                is ResultadoExecucao.Interrompido -> {
                    mostrar(resultado.saida)
                    "Linha ${resultado.linha}: ${resultado.mensagem}"
                }
            }
        } catch (e: ErroTypeC) {
            e.formatar()
        } catch (e: Exception) {
            e.message ?: "erro desconhecido"
        }
        if (falha != null) io.stdout("\n$falha\n")
        io.exited(if (falha == null) 0 else 1)
        return if (falha == null) TaskResult.Success else TaskResult.Failed(falha)
    }
}

private class GerarC(
    override val name: TaskName,
    private val ficheiro: File,
    private val consola: RunConsole,
) : Task, AlwaysRun {
    override val inputs: TaskInputs get() = TaskInputsImpl()
    override val outputs: TaskOutputs get() = TaskOutputsImpl()

    override suspend fun execute(ctx: TaskContext): TaskResult {
        val io: ProgramIo = consola.io ?: return TaskResult.Failed("Este CodeAssist não tem consola de execução.")
        io.started()
        val destino = File(ficheiro.absoluteFile.parentFile, ficheiro.nameWithoutExtension + ".c")
        val falha: String? = try {
            if (destino.exists() && destino.useLines { it.firstOrNull() } != MARCA) {
                "Já existe um ${destino.name} que não foi gerado pelo PortugolTipado. Mude-lhe o nome."
            } else {
                val texto = ficheiro.readText()
                val programa = Parser(tokenizarFonte(texto), texto, ficheiro.name).parsear()
                val resolucao = Resolvedor(File(ficheiro.absoluteFile.parentFile, "pacotes"))
                    .resolver(programa, texto, ficheiro)
                Validador(texto).validar(resolucao.programa, resolucao.modulos)
                val codigo = Transpilador(tipagemSegura = false, codigoC = resolucao.codigoC)
                    .transpilarUnico(resolucao.programa, resolucao.modulos)
                val requisitos =
                    if (resolucao.requisitos.isEmpty()) ""
                    else "/* requisitos: " + resolucao.requisitos.joinToString(" ") + " */\n"
                destino.writeText(MARCA + "\n" + requisitos + codigo)
                null
            }
        } catch (e: ErroTypeC) {
            e.formatar()
        } catch (e: Exception) {
            e.message ?: "erro desconhecido"
        }
        io.stdout(if (falha == null) "Criado: ${destino.name}\n" else "$falha\n")
        io.exited(if (falha == null) 0 else 1)
        return if (falha == null) TaskResult.Success else TaskResult.Failed(falha)
    }
}
