package co.adilson889.typec

import android.content.Context
import android.os.Build
import co.adilson889.typec.graficos.ExecucaoGrafica
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Compila o C gerado com o clang que vem num APK à parte: desde o Android 10 só se pode executar
 * o que o instalador colocou na pasta de bibliotecas, nunca um binário descarregado pela app.
 */
class CompiladorNativo(private val context: Context) {

    private val pacotes = listOf("co.adilson889.portugol.ndk", "dev.codeassist.ndk")

    private fun pacote(): String? = pacotes.firstOrNull { nome ->
        runCatching { File(pasta(nome), "libllvmtools.so").isFile }.getOrDefault(false)
    }

    private fun pasta(pacote: String) =
        context.packageManager.getApplicationInfo(pacote, 0).nativeLibraryDir

    fun disponivel(): Boolean = pacote() != null

    private fun alvo() = when (Build.SUPPORTED_ABIS.first()) {
        "arm64-v8a" -> "aarch64-linux-android26"
        "armeabi-v7a" -> "armv7a-linux-androideabi26"
        "x86" -> "i686-linux-android26"
        else -> "x86_64-linux-android26"
    }

    private fun desempacotar(pacote: String): File {
        val raiz = File(context.filesDir, "toolchain")
        val marca = File(raiz, ".versao")
        val info = context.packageManager.getPackageInfo(pacote, 0)
        val versao = "$pacote ${info.lastUpdateTime}"
        if (marca.isFile && marca.readText() == versao) return raiz

        raiz.deleteRecursively()
        raiz.mkdirs()
        val assets = context.createPackageContext(pacote, 0).assets
        ZipInputStream(assets.open("toolchain.zip").buffered()).use { zip ->
            while (true) {
                val entrada = zip.nextEntry ?: break
                val destino = File(raiz, entrada.name)
                require(destino.canonicalPath.startsWith(raiz.canonicalPath + File.separator)) { "entrada inválida no compilador" }
                if (entrada.isDirectory) destino.mkdirs()
                else {
                    destino.parentFile?.mkdirs()
                    destino.outputStream().use { zip.copyTo(it) }
                }
            }
        }
        marca.writeText(versao)
        return raiz
    }

    private fun correr(comando: List<String>, pasta: File, bibliotecas: String?, segundos: Long): Pair<Int, String> {
        val registo = File(context.cacheDir, "saida.txt")
        val processo = ProcessBuilder(comando).directory(pasta).redirectErrorStream(true).redirectOutput(registo)
            .apply {
                if (bibliotecas != null) {
                    environment()["LD_LIBRARY_PATH"] = bibliotecas
                    // o Android não dá uma pasta de temporários que o clang possa usar
                    environment()["TMPDIR"] = pasta.absolutePath
                }
            }
            .start()
        processo.outputStream.close()
        val acabou = processo.waitFor(segundos, TimeUnit.SECONDS)
        if (!acabou) processo.destroyForcibly()
        val saida = registo.inputStream().use { entrada ->
            val dados = ByteArray(65536)
            var total = 0
            while (total < dados.size) {
                val n = entrada.read(dados, total, dados.size - total)
                if (n < 0) break
                total += n
            }
            String(dados, 0, total)
        }
        return if (acabou) processo.exitValue() to saida
        else -1 to "$saida\nO programa passou de $segundos segundos e foi parado."
    }

    /** Compila e executa. Chamar fora da linha principal. */
    fun executar(
        codigoC: String,
        pastaDoProjeto: File,
        graficos: ExecucaoGrafica? = null,
        aoCompilado: (Boolean, String) -> Unit = { _, _ -> }
    ): String {
        val pacote = pacote() ?: return "Falta o compilador: instala o plugin NDK."
        val libs = pasta(pacote)
        val raiz = desempacotar(pacote)
        val clang = File(raiz, "lib-clang").listFiles()?.firstOrNull { it.isDirectory }
            ?: return "O compilador instalado está incompleto."

        val trabalho = File(context.cacheDir, "nativo").apply { mkdirs() }
        val fonte = File(trabalho, "programa.c").apply { writeText(codigoC) }
        val programa = File(trabalho, "programa").apply { delete() }
        val extras = if (graficos == null) emptyList() else {
            listOf("graficos.h", "graficos_editor.c").forEach { nome ->
                context.assets.open("runtime/$nome").use { origem ->
                    File(trabalho, nome).outputStream().use { origem.copyTo(it) }
                }
            }
            listOf("-I", trabalho.path, File(trabalho, "graficos_editor.c").path)
        }

        val (codigo, mensagens) = correr(
            listOf(
                "$libs/libllvmtools.so", "clang", "--target=${alvo()}",
                "-resource-dir", clang.path, "--sysroot", File(raiz, "sysroot").path,
                "--ld-path=$libs/libld-gnu-lld.so", "-Wl,-z,max-page-size=16384",
                fonte.path
            ) + extras + listOf("-lm", "-o", programa.path), trabalho, libs, 120
        )
        val certo = codigo == 0 && programa.isFile
        aoCompilado(certo, mensagens)
        if (!certo) return "A compilação falhou:\n$mensagens"

        val carregador = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "/system/bin/linker64" else "/system/bin/linker"
        if (graficos != null) return graficos.correr(listOf(carregador, programa.path), pastaDoProjeto)
        val (saida, texto) = correr(listOf(carregador, programa.path), pastaDoProjeto, null, 30)
        return if (saida == 0) texto else "$texto\nO programa terminou com o código $saida."
    }
}
