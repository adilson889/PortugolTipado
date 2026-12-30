/*
 * PortugolTipado - Superconjunto de Portugol que compila para C
 * Copyright (C) 2026  Adilson C. Rafael
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package co.adilson889.typec.graficos

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.concurrent.thread

/**
 * Corre o programa compilado com o graficos_editor.c: lê os comandos da saída
 * dele, desenha-os no ecrã gráfico e devolve-lhe o toque e as teclas.
 * O resto da saída é texto normal. Usar fora da linha principal.
 */
class ExecucaoGrafica(
    context: Context,
    private val aoImprimir: (String) -> Unit
) {
    private val canvas = GraficosCanvas(context)

    @Volatile private var abriu = false
    @Volatile private var fechada = false
    @Volatile private var parado = false

    private val teclas = listOf(10, 27, 32, 37, 38, 39, 40) + ('0'.code..'9'.code) + ('A'.code..'Z'.code)

    fun correr(comando: List<String>, pasta: File): String {
        val processo = ProcessBuilder(comando).directory(pasta).redirectErrorStream(true)
            .apply {
                environment()["TC_ECRA_L"] = canvas.larguraTela().toString()
                environment()["TC_ECRA_A"] = canvas.alturaTela().toString()
            }
            .start()
        vigiar(processo)

        val texto = StringBuilder()
        var mostrado = 0
        var erro: String? = null
        val entrada = processo.inputStream.bufferedReader(Charsets.UTF_8)
        val resposta = processo.outputStream.bufferedWriter()
        try {
            while (true) {
                val c = entrada.read()
                if (c < 0) break
                if (c != 0x1E) {
                    if (texto.length < 65536) texto.append(c.toChar())
                    if (c == '\n'.code && !abriu) aoImprimir(texto.toString())
                    continue
                }
                val linha = entrada.readLine() ?: break
                if (linha == "Q") {
                    resposta.write(quadro())
                    resposta.newLine()
                    resposta.flush()
                    if (texto.length != mostrado) {
                        mostrado = texto.length
                        aoImprimir(texto.toString())
                    }
                } else {
                    executar(linha)
                }
            }
        } catch (e: Exception) {
            if (!parado) erro = e.message
        } finally {
            if (erro != null) processo.destroy()
        }

        val codigo = processo.waitFor()
        if (erro != null) texto.append("\n").append(erro)
        else if (codigo != 0 && !parado) texto.append("\nO programa terminou com o código $codigo.")
        return texto.toString().ifEmpty { "(o programa rodou mas não imprimiu nada)" }
    }

    /** Pára o programa se a janela for fechada, ou se não a abrir em 30 segundos. */
    private fun vigiar(processo: Process) {
        thread(isDaemon = true) {
            val inicio = System.currentTimeMillis()
            var fechadaDesde = 0L
            while (processo.isAlive) {
                val agora = System.currentTimeMillis()
                if (abriu && !canvas.janelaAberta()) {
                    if (fechadaDesde == 0L) fechadaDesde = agora
                }
                val fechou = fechadaDesde != 0L && agora - fechadaDesde > 2000
                if (fechou || (!abriu && agora - inicio > 30_000)) {
                    parado = fechou
                    processo.destroy()
                    break
                }
                Thread.sleep(200)
            }
        }
    }

    private fun executar(linha: String) {
        val tipo = linha.substringBefore(' ')
        val resto = linha.substringAfter(' ', "")
        fun n(quantos: Int) = resto.split(' ', limit = quantos + 1)
        fun i(partes: List<String>, k: Int) = partes[k].toInt()

        when (tipo) {
            "J" -> n(2).let {
                canvas.abraJanela(it.getOrElse(2) { "" }, i(it, 0), i(it, 1))
                abriu = true
            }
            "F" -> {
                fechada = true
                canvas.fecheJanela()
            }
            "C" -> n(3).let { canvas.definaCor(i(it, 0), i(it, 1), i(it, 2)) }
            "L" -> canvas.limpe()
            "P" -> n(2).let { canvas.desenhePonto(i(it, 0), i(it, 1)) }
            "N" -> n(4).let { canvas.desenheLinha(i(it, 0), i(it, 1), i(it, 2), i(it, 3)) }
            "R" -> n(5).let {
                if (it[4] == "1") canvas.preenchaRetangulo(i(it, 0), i(it, 1), i(it, 2), i(it, 3))
                else canvas.desenheRetangulo(i(it, 0), i(it, 1), i(it, 2), i(it, 3))
            }
            "E" -> n(5).let {
                if (it[4] == "1") canvas.preenchaElipse(i(it, 0), i(it, 1), i(it, 2), i(it, 3))
                else canvas.desenheElipse(i(it, 0), i(it, 1), i(it, 2), i(it, 3))
            }
            "S" -> canvas.definaTamanhoTexto(resto.toDouble())
            "T" -> n(2).let { canvas.desenheTexto(i(it, 0), i(it, 1), it.getOrElse(2) { "" }) }
        }
    }

    /** Desenha o quadro e devolve "x y botoes aberta teclas..." ao programa. */
    private fun quadro(): String = runBlocking {
        if (!fechada && canvas.janelaAberta()) canvas.renderize()
        withContext(Dispatchers.Main) {
            var botoes = 0
            for (b in 1..3) if (canvas.botaoMousePressionado(b)) botoes = botoes or (1 shl (b - 1))
            val aberta = if (canvas.janelaAberta()) 1 else 0
            val premidas = teclas.filter { canvas.teclaPressionada(it) }
            (listOf(canvas.mouseX(), canvas.mouseY(), botoes, aberta) + premidas).joinToString(" ")
        }
    }
}
