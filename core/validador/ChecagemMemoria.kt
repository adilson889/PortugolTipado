package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/** Recusa uso depois de 'libere', libertação dupla e 'libere' de texto que não veio de 'aloque'. */
class ChecagemMemoria(private val fonte: String) {

    private class Estado(
        val blocos: MutableMap<String, Int> = mutableMapOf(),
        val libertados: MutableSet<Int> = mutableSetOf(),
        val fixos: MutableSet<Int> = mutableSetOf()
    ) {
        fun copia() = Estado(blocos.toMutableMap(), libertados.toMutableSet(), fixos.toMutableSet())

        fun juntar(outro: Estado) {
            blocos.putAll(outro.blocos)
            libertados.addAll(outro.libertados)
            fixos.addAll(outro.fixos)
        }
    }

    private var proximo = 0
    private var estado = Estado()
    private var terminou = false

    private var paradas = mutableListOf<Estado>() // caminhos que saíram com 'pare'
    private var continuas = mutableListOf<Estado>() // caminhos que saltaram com 'continue'

    fun validar(programa: Programa) {
        for (funcao in programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>()) {
            val corpo = funcao.corpo ?: continue
            estado = Estado()
            funcao.parametros.forEach { estado.blocos[it.nome] = proximo++ }
            terminou = false
            bloco(corpo)
        }
        programa.inicio?.let {
            estado = Estado()
            terminou = false
            bloco(it.comandos)
        }
    }

    private fun bloco(comandos: List<No>) {
        for (comando in comandos) {
            if (terminou) return
            visitar(comando)
        }
    }

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun usar(nome: String, linha: Int) {
        val id = estado.blocos[nome] ?: return
        if (id in estado.libertados) erro(linha, "'$nome' foi usado depois de 'libere'")
    }

    private fun atribuir(nome: String, valor: No?) {
        if (valor is Identificador && valor.nome in estado.blocos) {
            estado.blocos[nome] = estado.blocos.getValue(valor.nome)
            return
        }
        val id = proximo++
        estado.blocos[nome] = id
        if (valor == null || valor is Texto) estado.fixos.add(id)
    }

    private fun libertar(nome: String, linha: Int) {
        val id = estado.blocos[nome] ?: return
        if (id in estado.libertados) erro(linha, "'$nome' já foi libertado com 'libere'")
        if (id in estado.fixos) erro(linha, "'$nome' não foi criado com 'aloque' e não pode ser libertado")
        estado.libertados.add(id)
    }

    private fun ramos(blocos: List<List<No>>, podeSaltar: Boolean) {
        val entrada = estado
        val saidas = mutableListOf<Estado>()
        for (comandos in blocos) {
            estado = entrada.copia()
            terminou = false
            bloco(comandos)
            if (!terminou) saidas.add(estado)
        }
        if (podeSaltar) saidas.add(entrada)
        terminou = saidas.isEmpty()
        estado = saidas.firstOrNull() ?: entrada
        saidas.drop(1).forEach { estado.juntar(it) }
    }

    private fun chegam(estados: List<Estado>) {
        for (outro in estados) {
            if (terminou) estado = outro.copia() else estado.juntar(outro)
            terminou = false
        }
    }

    // duas passagens: apanha o que foi libertado numa volta e usado na seguinte
    private fun ciclo(volta: () -> Unit, passo: () -> Unit = {}) {
        val entrada = estado.copia()
        val paradasDeFora = paradas
        val continuasDeFora = continuas
        paradas = mutableListOf()
        repeat(2) {
            terminou = false
            continuas = mutableListOf()
            volta()
            chegam(continuas)
            if (terminou) estado = entrada.copia() else passo()
        }
        terminou = false
        estado.juntar(entrada)
        chegam(paradas)
        paradas = paradasDeFora
        continuas = continuasDeFora
    }

    private fun visitar(no: No?) {
        when (no) {
            null -> return
            is Identificador -> usar(no.nome, no.linha)
            is DeclaracaoVariavel -> {
                visitar(no.valorInicial)
                if (no.tipo.base == TipoDado.TEXTO && !no.tipo.ehArray) atribuir(no.nome, no.valorInicial)
                else if (no.tipo.ehArray && (no.valorInicial as? ChamadaFuncao)?.nome in setOf("aloque", "@lista")) atribuir(no.nome, no.valorInicial)
                else estado.blocos.remove(no.nome)
            }
            is ComandoDeclaracoes -> no.declaracoes.forEach { visitar(it) }
            is Atribuicao -> {
                visitar(no.valor)
                val alvo = no.alvo
                if (alvo is Identificador && no.operador == "=") {
                    if (alvo.nome in estado.blocos) atribuir(alvo.nome, no.valor)
                } else visitar(alvo)
            }
            is ChamadaFuncao -> {
                val primeiro = no.argumentos.firstOrNull() as? Identificador
                if (no.nome == "libere" && primeiro != null) libertar(primeiro.nome, no.linha)
                else {
                    no.argumentos.forEach { visitar(it) }
                    if (no.nome == "realoque" && primeiro != null) libertar(primeiro.nome, no.linha)
                }
            }
            is OperacaoBinaria -> { visitar(no.esquerda); visitar(no.direita) }
            is OperacaoUnaria -> visitar(no.operando)
            is IncrementoDecremento -> visitar(no.alvo)
            is AcessoIndice -> { visitar(no.array); visitar(no.indice) }
            is AcessoCampo -> visitar(no.objeto)
            is ArrayLiteral -> no.valores.forEach { visitar(it) }
            is ComandoImprimir -> no.argumentos.forEach { visitar(it) }
            is ComandoLer -> visitar(no.alvo)
            is ExpressaoComando -> visitar(no.expressao)
            is ComandoRetorna -> { visitar(no.valor); terminou = true }
            is ComandoDispensar -> { paradas.add(estado.copia()); terminou = true }
            is ComandoIgnorar -> { continuas.add(estado.copia()); terminou = true }
            is ComandoSe -> {
                visitar(no.condicao)
                no.senaoSe.forEach { visitar(it.primeiro) }
                val blocos = listOf(no.entao) + no.senaoSe.map { it.segundo } + listOfNotNull(no.senao)
                ramos(blocos, no.senao == null)
            }
            is ComandoEscolher -> {
                visitar(no.valor)
                val paradasDeFora = paradas
                paradas = mutableListOf()
                ramos(no.casos.map { it.corpo } + listOfNotNull(no.padrao), no.padrao == null)
                chegam(paradas)
                paradas = paradasDeFora
            }
            is ComandoEnquanto -> ciclo({ visitar(no.condicao); bloco(no.corpo) })
            is ComandoFacaEnquanto -> ciclo({ bloco(no.corpo) }, { visitar(no.condicao) })
            is ComandoPara -> {
                visitar(no.inicializacao)
                ciclo({ visitar(no.condicao); bloco(no.corpo) }, { visitar(no.incremento) })
            }
            is ComandoParaCada -> {
                visitar(no.array)
                ciclo({ bloco(no.corpo) })
            }
            else -> return
        }
    }
}
