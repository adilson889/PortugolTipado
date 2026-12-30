package co.adilson889.typec

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * Recebe as acoes das notificacoes de atualizacao.
 *
 * "MAIS TARDE": fecha a notificacao sem abrir o ecra. O Worker volta a
 * avisar no proximo ciclo (15 minutos), ate o utilizador instalar.
 */
class AtualizacaoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AtualizacaoWorker.ACAO_MAIS_TARDE) {
            NotificationManagerCompat.from(context).cancel(AtualizacaoWorker.NOTIFICACAO)
        }
    }
}