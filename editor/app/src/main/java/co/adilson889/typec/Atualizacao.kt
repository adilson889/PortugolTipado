package co.adilson889.typec

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Uma versao publicada no repositorio, lida do versao.json na raiz do GitHub.
 * Todos os caminhos sao relativos a raiz do repositorio.
 */
data class VersaoRemota(
    val versionCode: Int,
    val versionName: String,
    val minimo: Int,
    val apk: String,
    val sha256: String,
    val tamanho: Long,
    val changelog: String
) {
    /** Compara com o codigo instalado. */
    fun maisNovaQue(versionCodeInstalado: Int): Boolean = versionCode > versionCodeInstalado

    /** Verdadeiro se a versao instalada esta abaixo do minimo exigido. */
    fun obrigatoria(versionCodeInstalado: Int): Boolean = versionCodeInstalado < minimo
}

/**
 * Logica do sistema de atualizacao. Le o versao.json do repositorio,
 * compara com a versao instalada, descarrega o APK e confere o hash antes
 * de o entregar ao instalador do sistema.
 *
 * Nao guarda estado e nao mostra nada na tela: quem chama decide o que
 * fazer com o resultado. O AtualizadorActivity usa isto a partir da
 * interface, e o AtualizacaoWorker usa em segundo plano.
 */
object Atualizacao {

    /** Repositorio do projeto. */
    private const val BASE = "https://raw.githubusercontent.com/adilson889/PortugolTipado/main/"
    private const val FICHEIRO_VERSAO = "versao.json"

    /** Ficheiro do APK descarregado, na cache da app. */
    private fun ficheiroApk(context: Context): File = File(context.cacheDir, "atualizacao.apk")

    // ------------------------------------------------------------
    // Leitura do versao.json
    // ------------------------------------------------------------

    private fun abrir(url: String, semCache: Boolean = false): HttpURLConnection {
        val ligacao = URL(url).openConnection() as HttpURLConnection
        if (semCache) {
            ligacao.useCaches = false
            ligacao.setRequestProperty("Cache-Control", "no-cache")
        }
        ligacao.connectTimeout = 10000
        ligacao.readTimeout = 15000
        return ligacao
    }

    private fun lerTexto(ligacao: HttpURLConnection): String {
        return try {
            if (ligacao.responseCode != 200) throw Exception("HTTP " + ligacao.responseCode)
            String(ligacao.inputStream.readBytes(), Charsets.UTF_8)
        } finally {
            ligacao.disconnect()
        }
    }

    /**
     * Le o versao.json do repositorio. Lanca excecao em caso de falha de rede
     * ou de formato. Devolve null se o ficheiro nao existir (versao antiga do
     * repositorio, antes do sistema de atualizacao).
     */
    fun lerVersaoRemota(): VersaoRemota? {
        val ligacao = abrir(BASE + FICHEIRO_VERSAO, semCache = true)
        return try {
            if (ligacao.responseCode == 404) return null
            val json = JSONObject(lerTexto(ligacao))
            VersaoRemota(
                versionCode = json.getInt("versionCode"),
                versionName = json.getString("versionName"),
                minimo = json.optInt("minimo", 0),
                apk = json.getString("apk"),
                sha256 = json.optString("sha256", ""),
                tamanho = json.optLong("tamanho", 0L),
                changelog = json.optString("changelog", "")
            )
        } finally {
            ligacao.disconnect()
        }
    }

    /** Le o HTML do changelog indicado no versao.json. */
    fun lerChangelog(versao: VersaoRemota): String {
        if (versao.changelog.isBlank()) return ""
        val ligacao = abrir(BASE + versao.changelog)
        return try {
            lerTexto(ligacao)
        } catch (e: Exception) {
            ""
        }
    }

    // ------------------------------------------------------------
    // Download e verificacao do APK
    // ------------------------------------------------------------

    /**
     * Descarrega o APK para a cache da app, substituindo o anterior.
     * O callback recebe (bytesLidos, totalBytes); totalBytes pode ser 0
     * se o servidor nao informar o tamanho.
     */
    fun baixarApk(
        context: Context,
        versao: VersaoRemota,
        aoProgredir: (lidos: Long, total: Long) -> Unit
    ): File {
        val destino = ficheiroApk(context)
        if (destino.exists()) destino.delete()

        val ligacao = abrir(versao.apk)
        try {
            if (ligacao.responseCode != 200) throw Exception("HTTP " + ligacao.responseCode)
            val total = if (versao.tamanho > 0) versao.tamanho else ligacao.contentLengthLong
            ligacao.inputStream.use { entrada ->
                destino.outputStream().use { saida ->
                    val buffer = ByteArray(16 * 1024)
                    var lidos = 0L
                    while (true) {
                        val n = entrada.read(buffer)
                        if (n <= 0) break
                        saida.write(buffer, 0, n)
                        lidos += n
                        aoProgredir(lidos, if (total > 0) total else 0L)
                    }
                }
            }
        } finally {
            ligacao.disconnect()
        }
        return destino
    }

    /** Confere o SHA-256 do ficheiro contra o valor esperado. */
    fun verificarHash(ficheiro: File, esperado: String): Boolean {
        if (esperado.isBlank()) return true // sem hash definido: nao bloqueia
        val digest = MessageDigest.getInstance("SHA-256")
        ficheiro.inputStream().use { entrada ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = entrada.read(buffer)
                if (n <= 0) break
                digest.update(buffer, 0, n)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        return hash.equals(esperado.trim(), ignoreCase = true)
    }

    // ------------------------------------------------------------
    // Instalacao
    // ------------------------------------------------------------

    /**
     * Abre o instalador do sistema para o APK dado. Usa o FileProvider
     * declarado no manifesto (authority packageName + ".ficheiros").
     */
    fun instalar(context: Context, apk: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".ficheiros",
            apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /** Verdadeiro se o sistema permite pedir a instalacao de pacotes. */
    fun podeInstalar(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    /**
     * Abre as definicoes para o utilizador autorizar a instalacao de pacotes.
     * Chamar quando podeInstalar devolve falso.
     */
    fun pedirPermissaoInstalacao(activity: Activity, codigo: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:" + activity.packageName)
            }
            activity.startActivityForResult(intent, codigo)
        }
    }

    // ------------------------------------------------------------
    // Notas do changelog, para a notificacao
    // ------------------------------------------------------------

    /**
     * Extrai uma linha curta de descricao do changelog (primeiro titulo h1/h2
     * ou primeiro texto), usada no corpo da notificacao. Sem HTML.
     */
    fun resumoChangelog(html: String): String {
        if (html.isBlank()) return ""
        val semTags = html
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("&[a-zA-Z]+;"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (semTags.length > 160) semTags.substring(0, 157) + "..." else semTags
    }
}