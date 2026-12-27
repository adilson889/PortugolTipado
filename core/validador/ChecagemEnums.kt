package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/**
 * 'enumere': um valor de enumeração só se mistura com a própria enumeração,
 * e um 'escolha' sobre ela tem de tratar todos os valores.
 */
class ChecagemEnums(private val fonte: String, globais: List<No>) {

    private val enums = globais.filterIsInstance<DeclaracaoEnum>().associateBy { it.nome }
    private val valores = enums.values.flatMap { e -> e.valores.map { it to e.nome } }.toMap()
    private val funcoes = globais.filterIsInstance<DeclaracaoFuncao>().associateBy { it.nome }
    private var variaveis = mutableMapOf<String, String?>()
    private var retorno: String? = null

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun enumDe(tipo: Tipo) = tipo.nomeStruct?.takeIf { it in enums }

    fun validar(programa: Programa) {
        val declarados = enums.values.toList()
        val nomes = mutableSetOf<String>()
        for (e in declarados) {
            if (e.valores.isEmpty()) erro(e.linha, "'${e.nome}' não tem valores")
            for (nome in listOf(e.nome) + e.valores)
                if (!nomes.add(nome) || nome in funcoes) erro(e.linha, "o nome '$nome' está repetido")
        }
        programa.declaracoesGlobais.filterIsInstance<DeclaracaoStruct>().forEach { s ->
            s.campos.find { enumDe(it.tipo) != null }?.let {
                erro(it.linha, "ainda não é possível usar uma enumeração como campo de estrutura")
            }
        }
        for (funcao in programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>()) {
            semArray(funcao.tipoRetorno, funcao.linha)
            variaveis = mutableMapOf()
            retorno = enumDe(funcao.tipoRetorno)
            funcao.parametros.forEach { declarar(it.nome, it.tipo, it.linha) }
            funcao.corpo?.let { bloco(it) }
        }
        programa.inicio?.let {
            variaveis = mutableMapOf()
            retorno = null
            bloco(it.comandos)
        }
    }

    private fun semArray(tipo: Tipo, linha: Int) {
        if (enumDe(tipo) != null && (tipo.ehArray || tipo.ehArray2D))
            erro(linha, "ainda não há arrays de enumerações")
    }

    private fun declarar(nome: String, tipo: Tipo, linha: Int) {
        if (nome in valores || nome in enums) erro(linha, "'$nome' já pertence a uma enumeração")
        semArray(tipo, linha)
        variaveis[nome] = enumDe(tipo)
    }

    private fun declaracao(no: DeclaracaoVariavel) {
        val esperado = enumDe(no.tipo)
        if (esperado != null && no.valorInicial == null) erro(no.linha, "'${no.nome}' precisa de um valor de '$esperado'")
        no.valorInicial?.let { exigir(it, esperado, no.linha) }
        val inicial = no.valorInicial
        if (no.ehConservada && inicial is Identificador && inicial.nome !in valores)
            erro(no.linha, "'conserve' precisa de um valor fixo da enumeração")
        declarar(no.nome, no.tipo, no.linha)
    }

    private fun exigir(no: No, esperado: String?, linha: Int) {
        val tipo = tipoDe(no)
        if (tipo == esperado) return
        if (esperado != null) erro(linha, "esperado um valor de '$esperado'")
        erro(linha, "um valor de '$tipo' não pode ser usado aqui")
    }

    /** Verifica a expressão e devolve a enumeração a que pertence (null se não for de nenhuma). */
    private fun tipoDe(no: No): String? {
        when (no) {
            is Identificador -> return if (no.nome in variaveis) variaveis[no.nome] else valores[no.nome]
            is ChamadaFuncao -> {
                val funcao = funcoes[no.nome]
                no.argumentos.forEachIndexed { i, a ->
                    exigir(a, funcao?.parametros?.getOrNull(i)?.let { enumDe(it.tipo) }, no.linha)
                }
                return funcao?.let { enumDe(it.tipoRetorno) }
            }
            is OperacaoBinaria -> {
                val a = tipoDe(no.esquerda)
                val b = tipoDe(no.direita)
                if (a != null || b != null) {
                    if (no.operador != "==" && no.operador != "!=")
                        erro(no.linha, "enumerações só se comparam com '==' e '!='")
                    if (a != b) erro(no.linha, "só se compara com um valor da mesma enumeração")
                }
            }
            is OperacaoUnaria -> exigir(no.operando, null, no.linha)
            is AcessoIndice -> { exigir(no.array, null, no.linha); exigir(no.indice, null, no.linha) }
            is AcessoCampo -> exigir(no.objeto, null, no.linha)
            is ArrayLiteral -> no.valores.forEach { exigir(it, null, no.linha) }
            else -> {}
        }
        return null
    }

    private fun bloco(comandos: List<No>) {
        val antes = variaveis.toMutableMap()
        comandos.forEach { ver(it) }
        variaveis = antes
    }

    private fun escolher(no: ComandoEscolher) {
        val tipo = tipoDe(no.valor)
        val tratados = mutableSetOf<String>()
        for (caso in no.casos) {
            exigir(caso.valor, tipo, caso.linha)
            if (tipo != null) {
                val nome = (caso.valor as? Identificador)?.nome
                if (nome == null || valores[nome] != tipo) erro(caso.linha, "o 'caso' tem de ser um valor de '$tipo'")
                if (!tratados.add(nome)) erro(caso.linha, "'$nome' já foi tratado")
            }
            bloco(caso.corpo)
        }
        no.padrao?.let { bloco(it) }
        if (tipo != null && no.padrao == null) {
            val emFalta = enums.getValue(tipo).valores.filter { it !in tratados }
            if (emFalta.isNotEmpty()) erro(no.linha, "falta tratar no 'escolha': ${emFalta.joinToString(", ")}")
        }
    }

    private fun ver(no: No?) {
        when (no) {
            null -> return
            is DeclaracaoVariavel -> declaracao(no)
            is ComandoDeclaracoes -> no.declaracoes.forEach { declaracao(it) }
            is Atribuicao -> {
                val alvo = tipoDe(no.alvo)
                if ((no.alvo as? Identificador)?.nome in valores) erro(no.linha, "um valor de enumeração não se altera")
                if (alvo != null && no.operador != "=") erro(no.linha, "uma enumeração só aceita '='")
                exigir(no.valor, alvo, no.linha)
            }
            is IncrementoDecremento -> exigir(no.alvo, null, no.linha)
            is ComandoImprimir -> no.argumentos.forEach { exigir(it, null, no.linha) }
            is ComandoLer -> exigir(no.alvo, null, no.linha)
            is ComandoRetorna -> no.valor?.let { exigir(it, retorno, no.linha) }
                ?: run { if (retorno != null) erro(no.linha, "falta devolver um valor de '$retorno'") }
            is ExpressaoComando -> tipoDe(no.expressao)
            is ComandoEscolher -> escolher(no)
            is ComandoSe -> {
                exigir(no.condicao, null, no.linha)
                bloco(no.entao)
                no.senaoSe.forEach { exigir(it.primeiro, null, no.linha); bloco(it.segundo) }
                no.senao?.let { bloco(it) }
            }
            is ComandoEnquanto -> { exigir(no.condicao, null, no.linha); bloco(no.corpo) }
            is ComandoFacaEnquanto -> { bloco(no.corpo); exigir(no.condicao, null, no.linha) }
            is ComandoPara -> {
                val antes = variaveis.toMutableMap()
                ver(no.inicializacao)
                no.condicao?.let { exigir(it, null, no.linha) }
                ver(no.incremento)
                bloco(no.corpo)
                variaveis = antes
            }
            is ComandoParaCada -> {
                val antes = variaveis.toMutableMap()
                declarar(no.nomeElemento, no.tipoElemento, no.linha)
                bloco(no.corpo)
                variaveis = antes
            }
            is ChamadaFuncao -> tipoDe(no)
            else -> return
        }
    }

    // As restantes verificações veem cada enumeração como um inteiro constante.

    private fun inteiro(t: Tipo) = if (enumDe(t) != null) Tipo(TipoDado.INTEIRO) else t

    private fun baixarDecl(d: DeclaracaoVariavel) = d.copy(tipo = inteiro(d.tipo))

    private fun baixar(comandos: List<No>): List<No> = comandos.map { baixar(it) }

    private fun baixar(no: No): No = when (no) {
        is DeclaracaoVariavel -> baixarDecl(no)
        is ComandoDeclaracoes -> no.copy(declaracoes = no.declaracoes.map { baixarDecl(it) })
        is ComandoSe -> no.copy(
            entao = baixar(no.entao),
            senaoSe = no.senaoSe.map { Par(it.primeiro, baixar(it.segundo)) },
            senao = no.senao?.let { baixar(it) }
        )
        is ComandoEscolher -> no.copy(
            casos = no.casos.map { it.copy(corpo = baixar(it.corpo)) },
            padrao = no.padrao?.let { baixar(it) }
        )
        is ComandoEnquanto -> no.copy(corpo = baixar(no.corpo))
        is ComandoFacaEnquanto -> no.copy(corpo = baixar(no.corpo))
        is ComandoPara -> no.copy(inicializacao = no.inicializacao?.let { baixar(it) }, corpo = baixar(no.corpo))
        is ComandoParaCada -> no.copy(corpo = baixar(no.corpo))
        else -> no
    }

    fun baixar(programa: Programa): Programa = programa.copy(
        declaracoesGlobais = programa.declaracoesGlobais.filter { it !is DeclaracaoEnum }.map { d ->
            if (d !is DeclaracaoFuncao) d else d.copy(
                tipoRetorno = inteiro(d.tipoRetorno),
                parametros = d.parametros.map { it.copy(tipo = inteiro(it.tipo)) },
                corpo = d.corpo?.let { baixar(it) }
            )
        },
        inicio = programa.inicio?.let { it.copy(comandos = baixar(it.comandos)) }
    )

    fun constantes() = Programa(
        emptyList(),
        valores.keys.map { DeclaracaoVariavel(Tipo(TipoDado.INTEIRO), it, null, 0, true) },
        null
    )
}
