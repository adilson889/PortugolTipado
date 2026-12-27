package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/** Recusa array sem valor, leitura de variável ou campo sem valor em algum caminho e divisão por zero constante. */
class ChecagemValores(private val fonte: String) {

    private var semValor = mutableSetOf<String>()
    private var constantes = mutableMapOf<String, Double>()
    private var saltos = mutableListOf<Set<String>>()
    private var terminou = false
    private var opacos = setOf<String>()
    private var estruturas = mapOf<String, DeclaracaoStruct>()
    private var funcoes = setOf<String>()

    fun validar(programa: Programa, modulos: List<Programa> = emptyList()) {
        opacos = (modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais)
            .filterIsInstance<DeclaracaoTipo>().map { it.nome }.toSet()
        val globais = modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais
        estruturas = globais.filterIsInstance<DeclaracaoStruct>().associateBy { it.nome }
        funcoes = globais.filterIsInstance<DeclaracaoFuncao>().map { it.nome }.toSet()
        for (funcao in programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>()) {
            funcao.corpo?.let { corpo(it) }
        }
        programa.inicio?.let { corpo(it.comandos) }
    }

    private fun corpo(comandos: List<No>) {
        semValor = mutableSetOf()
        constantes = mutableMapOf()
        saltos = mutableListOf()
        terminou = false
        bloco(comandos)
    }

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun bloco(comandos: List<No>) {
        val antes = semValor.toSet()
        val constantesAntes = constantes.toMutableMap()
        val locais = mutableSetOf<String>()
        for (comando in comandos) {
            if (terminou) break
            if (comando is DeclaracaoVariavel) locais.add(comando.nome)
            if (comando is ComandoDeclaracoes) comando.declaracoes.forEach { locais.add(it.nome) }
            visitar(comando)
        }
        // um nome declarado dentro do bloco não altera o de fora
        for (nome in locais) {
            esquecer(nome)
            semValor.addAll(antes.filter { it.substringBefore('.') == nome })
        }
        constantes = constantesAntes
    }

    private fun constante(no: No?): Double? = when (no) {
        is Numero -> no.valor.toDoubleOrNull()
        is Identificador -> constantes[no.nome]
        is OperacaoUnaria -> if (no.operador == "-") constante(no.operando)?.let { -it } else null
        is OperacaoBinaria -> {
            val a = constante(no.esquerda)
            val b = constante(no.direita)
            if (a == null || b == null) null
            else when (no.operador) {
                "+" -> a + b
                "-" -> a - b
                "*" -> a * b
                else -> null
            }
        }
        else -> null
    }

    private fun divisor(operador: String, valor: No, linha: Int) {
        if (operador in listOf("/", "%", "/=", "%=") && constante(valor) == 0.0) {
            erro(linha, "divisão por zero")
        }
    }

    private fun declarar(no: DeclaracaoVariavel) {
        visitar(no.valorInicial)
        constantes.remove(no.nome)
        esquecer(no.nome)
        if (no.valorInicial == null) {
            if (no.tipo.ehArray || no.tipo.ehArray2D)
                erro(no.linha, "o array '${no.nome}' precisa de um valor (ex: = {0} para começar a zeros)")
            val estrutura = no.tipo.nomeStruct?.takeIf { it !in opacos }?.let { estruturas[it] }
            if (estrutura != null) estrutura.campos.forEach { semValor.add("${no.nome}.${it.nome}") }
            else semValor.add(no.nome)
        }
        if (no.ehConstante) constante(no.valorInicial)?.let { constantes[no.nome] = it }
    }

    private fun escrever(alvo: No?) {
        val dono = (alvo as? AcessoCampo)?.objeto as? Identificador
        when {
            alvo is Identificador -> esquecer(alvo.nome)
            alvo is AcessoCampo && dono != null -> semValor.remove("${dono.nome}.${alvo.campo}")
            else -> visitar(alvo)
        }
    }

    private fun esquecer(nome: String) {
        semValor.removeAll { it.substringBefore('.') == nome }
    }

    private fun exigirValor(nome: String, linha: Int) {
        if (nome in semValor) erro(linha, "'$nome' foi usado sem ter valor")
        semValor.find { it.startsWith("$nome.") }?.let { erro(linha, "'$it' ainda não tem valor") }
    }

    // junta os caminhos que continuam: basta um sem valor para o nome ficar sem valor
    private fun juntar(saidas: List<Set<String>>) {
        terminou = saidas.isEmpty()
        semValor = saidas.flatten().toMutableSet()
    }

    private fun ramos(blocos: List<List<No>>, podeSaltar: Boolean) {
        val entrada = semValor.toSet()
        val saidas = mutableListOf<Set<String>>()
        for (comandos in blocos) {
            semValor = entrada.toMutableSet()
            terminou = false
            bloco(comandos)
            if (!terminou) saidas.add(semValor.toSet())
        }
        if (podeSaltar) saidas.add(entrada)
        juntar(saidas)
    }

    // devolve os estados dos 'pare' e 'continue' apanhados dentro
    private fun comSaltos(acao: () -> Unit): List<Set<String>> {
        val fora = saltos
        saltos = mutableListOf()
        acao()
        val dentro = saltos
        saltos = fora
        return dentro
    }

    // o corpo pode não correr: o que ele atribui não conta depois do ciclo
    private fun cicloOpcional(volta: () -> Unit) {
        val entrada = semValor.toMutableSet()
        comSaltos { volta() }
        semValor = entrada
        terminou = false
    }

    private fun visitar(no: No?) {
        when (no) {
            null -> return
            is Identificador -> exigirValor(no.nome, no.linha)
            is DeclaracaoVariavel -> declarar(no)
            is ComandoDeclaracoes -> no.declaracoes.forEach { declarar(it) }
            is Atribuicao -> {
                visitar(no.valor)
                divisor(no.operador, no.valor, no.linha)
                if (no.operador == "=") escrever(no.alvo) else visitar(no.alvo)
            }
            is ComandoLer -> escrever(no.alvo)
            is LeiaCampo -> { visitar(no.idCampo); escrever(no.alvo) }
            is OperacaoBinaria -> {
                visitar(no.esquerda)
                visitar(no.direita)
                divisor(no.operador, no.direita, no.linha)
            }
            is OperacaoUnaria -> visitar(no.operando)
            is IncrementoDecremento -> visitar(no.alvo)
            is ChamadaFuncao ->
                if (no.nome == "copie" && no.nome !in funcoes && no.argumentos.size == 2) {
                    visitar(no.argumentos[1])
                    escrever(no.argumentos[0])
                } else no.argumentos.forEach { visitar(it) }
            is AcessoIndice -> { visitar(no.array); visitar(no.indice) }
            is AcessoCampo -> {
                val dono = no.objeto as? Identificador
                if (dono == null) visitar(no.objeto)
                else {
                    if (dono.nome in semValor) exigirValor(dono.nome, no.linha)
                    exigirValor("${dono.nome}.${no.campo}", no.linha)
                }
            }
            is ArrayLiteral -> no.valores.forEach { visitar(it) }
            is ComandoImprimir -> no.argumentos.forEach { visitar(it) }
            is ExpressaoComando -> visitar(no.expressao)
            is ComandoRetorna -> { visitar(no.valor); terminou = true }
            is ComandoDispensar, is ComandoIgnorar -> { saltos.add(semValor.toSet()); terminou = true }
            is ComandoSe -> {
                visitar(no.condicao)
                no.senaoSe.forEach { visitar(it.primeiro) }
                val blocos = listOf(no.entao) + no.senaoSe.map { it.segundo } + listOfNotNull(no.senao)
                ramos(blocos, no.senao == null)
            }
            is ComandoEscolher -> {
                visitar(no.valor)
                val dentro = comSaltos {
                    ramos(no.casos.map { it.corpo } + listOfNotNull(no.padrao), no.padrao == null)
                }
                if (dentro.isNotEmpty()) {
                    juntar(dentro + if (terminou) emptyList() else listOf(semValor.toSet()))
                    saltos.addAll(dentro)
                }
            }
            is ComandoEnquanto -> {
                visitar(no.condicao)
                cicloOpcional { bloco(no.corpo) }
            }
            is ComandoPara -> {
                visitar(no.inicializacao)
                visitar(no.condicao)
                cicloOpcional {
                    bloco(no.corpo)
                    terminou = false
                    visitar(no.incremento)
                }
            }
            is ComandoParaCada -> {
                visitar(no.array)
                cicloOpcional {
                    esquecer(no.nomeElemento)
                    bloco(no.corpo)
                }
            }
            is ComandoFacaEnquanto -> {
                val dentro = comSaltos { bloco(no.corpo) }
                juntar(dentro + if (terminou) emptyList() else listOf(semValor.toSet()))
                if (!terminou) visitar(no.condicao)
            }
            else -> return
        }
    }
}
