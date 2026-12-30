package co.adilson889.typec

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * Verifica em segundo plano se ha uma versao nova, e notifica o utilizador.
 *
 * A notificacao aparece no topo do ecra (heads-up), como uma chamada ou
 * mensagem, com duas acoes: "Ver detalhes" (abre o ecra de atualizacao) e
 * "Mais tarde" (fecha a notificacao sem abrir).
 *
 * Corre periodicamente (ver AgendadorAtualizacao). Le o versao.json, compara
 * com o codigo instalado e, se houver versao mais recente, mostra a
 * notificacao. Cancela-se sozinha quando o utilizador instala a versao nova.
 */
class AtualizacaoWorker(
    context: Context,
    parametros: WorkerParameters
) : Worker(context, parametros) {

    companion object {
        const val CANAL = "atualizacoes"
        const val NOTIFICACAO = 9001
        const val ACAO_VER = "co.adilson889.typec.VER_ATUALIZACAO"
        const val ACAO_MAIS_TARDE = "co.adilson889.typec.MAIS_TARDE"
    }

    override fun doWork(): Result {
        val context = applicationContext
        return try {
            val versao = Atualizacao.lerVersaoRemota() ?: return Result.success()
            val instalado = codigoInstalado(context)
            if (!versao.maisNovaQue(instalado)) {
                NotificationManagerCompat.from(context).cancel(NOTIFICACAO)
                return Result.success()
            }
            notificar(context, versao, obrigatoria = versao.obrigatoria(instalado))
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    private fun codigoInstalado(context: Context): Int {
        return try {
            val p = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                p.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                p.versionCode
            }
        } catch (e: Exception) {
            0
        }
    }

    private fun criarCanal(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val gestor = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (gestor.getNotificationChannel(CANAL) != null) return
        val canal = NotificationChannel(
            CANAL,
            "Atualizações",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Avisos de novas versões do PortugolTipado"
            enableVibration(true)
            enableLights(true)
        }
        gestor.createNotificationChannel(canal)
    }

    private fun notificar(context: Context, versao: VersaoRemota, obrigatoria: Boolean) {
        criarCanal(context)

        // Acao principal: abrir o ecra de atualizacao
        val intentVer = Intent(context, AtualizadorActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            action = ACAO_VER
            putExtra(AtualizadorActivity.EXTRA_VERSION_CODE, versao.versionCode)
            putExtra(AtualizadorActivity.EXTRA_VERSION_NAME, versao.versionName)
            putExtra(AtualizadorActivity.EXTRA_APK, versao.apk)
            putExtra(AtualizadorActivity.EXTRA_SHA256, versao.sha256)
            putExtra(AtualizadorActivity.EXTRA_TAMANHO, versao.tamanho)
            putExtra(AtualizadorActivity.EXTRA_CHANGELOG, versao.changelog)
            putExtra(AtualizadorActivity.EXTRA_OBRIGATORIA, obrigatoria)
        }
        val pendenteVer = PendingIntent.getActivity(
            context, 1, intentVer,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Acao secundaria: fechar sem abrir
        val intentMaisTarde = Intent(context, AtualizacaoReceiver::class.java).apply {
            action = ACAO_MAIS_TARDE
        }
        val pendenteMaisTarde = PendingIntent.getBroadcast(
            context, 2, intentMaisTarde,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val texto = if (obrigatoria) {
            "Atualização obrigatória. Toca para instalar."
        } else {
            "Toca para ver o que mudou e instalar."
        }

        val builder = NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("PortugolTipado " + versao.versionName)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setContentIntent(pendenteVer)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false)

        // "Ver detalhes" como acao (aparece no corpo expandido)
        builder.addAction(
            android.R.drawable.ic_menu_view,
            "VER DETALHES",
            pendenteVer
        )

        // "Mais tarde" (nao aparece se for obrigatoria)
        if (!obrigatoria) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "MAIS TARDE",
                pendenteMaisTarde
            )
        }

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICACAO, builder.build())
        } catch (e: SecurityException) {
            // Utilizador desligou notificacoes: nao ha nada a fazer
        }
    }
}