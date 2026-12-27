package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/** O C não garante a ordem em que calcula as partes de uma instrução: o resultado não pode depender dela. */
class ChecagemOrdem(private val fonte: String) {

    private var funcoes = mapOf<String, DeclaracaoFuncao>()
    private val comEfeito = mutableSetOf<String>()

    fun validar(programa: Programa, modulos: List<Programa>) {
        funcoes = (modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais)
            .filterIsInstance<DeclaracaoFuncao>().associateBy { it.nome }
        comEfeito.clear()
        comEfeito.addAll(listOf("leia_ficheiro", "grave_ficheiro").filter { it !in funcoes })
        // repete até não aparecerem mais: uma função herda o efeito das que chama
        do {
            val novas = funcoes.values.filter { it.nome !in comEfeito && temEfeito(it) }
            comEfeito.addAll(novas.map { it.nome })
        } while (novas.isNotEmpty())

        programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>().forEach { f -> f.corpo?.forEach { ver(it) } }
        programa.inicio?.comandos?.forEach { ver(it) }
    }

    private fun temEfeito(f: DeclaracaoFuncao): Boolean {
        val corpo = f.corpo ?: return true // função externa: não se sabe o que faz
        if (f.parametros.any { it.ehAlterar }) return true
        val arrays = f.parametros.filter { it.tipo.ehArray && !it.ehConstante }.map { it.nome }.toSet()
        return corpo.any { c ->
            algum(c) {
                it is ComandoImprimir || it is ComandoLer ||
                    (it is DeclaracaoVariavel && it.ehConservada) ||
                    (it is Atribuicao && raiz(it.alvo) in arrays) ||
                    (it is IncrementoDecremento && raiz(it.alvo) in arrays) ||
                    (it is ChamadaFuncao && it.nome in comEfeito)
            }
        }
    }

    private fun algum(no: No, teste: (No) -> Boolean): Boolean = teste(no) || filhos(no).any { algum(it, teste) }

    private fun raiz(no: No): String? = when (no) {
        is Identificador -> no.nome
        is AcessoIndice -> raiz(no.array)
        is ChamadaFuncao -> if (no.nome == "@fatia") raiz(no.argumentos[0]) else null
        is AcessoCampo -> raiz(no.objeto)
        else -> null
    }

    private fun juntar(no: No, teste: (No) -> Collection<String>): Set<String> =
        (teste(no) + filhos(no).flatMap { juntar(it, teste) }).toSet()

    private fun lidos(no: No) = juntar(no) { if (it is Identificador) listOf(it.nome) else emptyList() }

    /** Variáveis que as chamadas dentro desta parte podem alterar. */
    private fun alterados(no: No) = juntar(no) { c ->
        if (c !is ChamadaFuncao) return@juntar emptyList()
        val funcao = funcoes[c.nome]
            ?: return@juntar if (c.nome == "leia_ficheiro")
                listOfNotNull(c.argumentos.getOrNull(1)?.let { raiz(it) })
            else if (c.nome == "copie" || c.nome == "junte")
                listOfNotNull(c.argumentos.firstOrNull()?.let { raiz(it) }) else emptyList()
        funcao.parametros.zip(c.argumentos)
            .filter { (p, _) -> p.ehAlterar || (p.tipo.ehArray && !p.ehConstante && c.nome in comEfeito) }
            .mapNotNull { raiz(it.second) }
    }

    private fun semOrdem(partes: List<No>, linha: Int) {
        if (partes.size < 2) return
        val chamam = partes.filter { p -> algum(p) { it is ChamadaFuncao && it.nome in comEfeito } }
        if (chamam.size > 1) throw ErroValidacao(
            "o C não garante a ordem destas chamadas: guarda cada resultado numa variável, uma por linha", linha, fonte
        )
        for (a in partes) for (b in partes) {
            if (a === b) continue
            val comum = alterados(a).intersect(lidos(b)).firstOrNull() ?: continue
            throw ErroValidacao(
                "uma chamada altera '$comum' na mesma instrução que o usa: faz a chamada numa linha à parte", linha, fonte
            )
        }
    }

    private fun ver(no: No) {
        when (no) {
            // '&&' e '||' calculam sempre a esquerda primeiro
            is OperacaoBinaria -> if (no.operador != "&&" && no.operador != "||")
                semOrdem(listOf(no.esquerda, no.direita), no.linha)
            is ChamadaFuncao -> semOrdem(no.argumentos, no.linha)
            is ComandoImprimir -> semOrdem(no.argumentos, no.linha)
            is ArrayLiteral -> semOrdem(no.valores, no.linha)
            is AcessoIndice -> semOrdem(listOf(no.array, no.indice), no.linha)
            is Atribuicao -> semOrdem(
                if (no.operador == "=" && no.alvo is Identificador) listOf(no.valor) else listOf(no.alvo, no.valor),
                no.linha
            )
            else -> {}
        }
        filhos(no).forEach { ver(it) }
    }
}

internal fun filhos(no: No): List<No> = when (no) {
    is DeclaracaoVariavel -> listOfNotNull(no.valorInicial)
    is ComandoDeclaracoes -> no.declaracoes
    is Atribuicao -> listOf(no.alvo, no.valor)
    is IncrementoDecremento -> listOf(no.alvo)
    is OperacaoBinaria -> listOf(no.esquerda, no.direita)
    is OperacaoUnaria -> listOf(no.operando)
    is ChamadaFuncao -> no.argumentos
    is AcessoIndice -> listOf(no.array, no.indice)
    is AcessoCampo -> listOf(no.objeto)
    is ArrayLiteral -> no.valores
    is ComandoImprimir -> no.argumentos
    is ComandoLer -> listOf(no.alvo)
    is ExpressaoComando -> listOf(no.expressao)
    is ComandoRetorna -> listOfNotNull(no.valor)
    is ComandoSe -> listOf(no.condicao) + no.entao + no.senaoSe.flatMap { listOf(it.primeiro) + it.segundo } +
        no.senao.orEmpty()
    is ComandoEscolher -> listOf(no.valor) + no.casos.flatMap { listOf(it.valor) + it.corpo } + no.padrao.orEmpty()
    is ComandoEnquanto -> listOf(no.condicao) + no.corpo
    is ComandoFacaEnquanto -> no.corpo + no.condicao
    is ComandoPara -> listOfNotNull(no.inicializacao, no.condicao, no.incremento) + no.corpo
    is ComandoParaCada -> listOf(no.array) + no.corpo
    else -> emptyList()
}
