package co.adilson889.typec

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Agenda a verificacao periodica de atualizacoes.
 *
 * Chamar agendar() uma vez no arranque da app (SplashActivity ou MainActivity).
 * O WorkManager garante que so existe um pedido ativo, mesmo que agendar()
 * seja chamado varias vezes.
 */
object AgendadorAtualizacao {

    private const val NOME = "verifica_atualizacao"

    /** Intervalo entre verificacoes. 15 minutos e o minimo do WorkManager. */
    private const val INTERVALO_MINUTOS = 15L

    fun agendar(context: Context) {
        val pedido = PeriodicWorkRequestBuilder<AtualizacaoWorker>(
            INTERVALO_MINUTOS, TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            NOME,
            ExistingPeriodicWorkPolicy.KEEP,
            pedido
        )
    }
}