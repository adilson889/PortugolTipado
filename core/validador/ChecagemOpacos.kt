package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/** Tipos opacos ('tipo Nome = TipoC'): só se guardam, passam e testam com 'existe'. */
class ChecagemOpacos(private val fonte: String) {

    private var opacos = setOf<String>()
    private var estruturas = setOf<String>()
    private var funcoes = mapOf<String, DeclaracaoFuncao>()
    private var variaveis = mutableMapOf<String, String?>()
    private var retorno: String? = null

    fun validar(programa: Programa, modulos: List<Programa>) {
        val globais = modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais
        opacos = globais.filterIsInstance<DeclaracaoTipo>().map { it.nome }.toSet()
        estruturas = globais.filterIsInstance<DeclaracaoStruct>().map { it.nome }.toSet()
        funcoes = globais.filterIsInstance<DeclaracaoFuncao>().associateBy { it.nome }

        for (decl in programa.declaracoesGlobais) {
            if (decl is DeclaracaoStruct) {
                decl.campos.forEach {
                    conhecido(it.tipo, it.linha)
                    if (opaco(it.tipo) != null) erro(it.linha, "um tipo opaco não pode ser campo de estrutura")
                }
            }
            if (decl !is DeclaracaoFuncao) continue
            variaveis = mutableMapOf()
            conhecido(decl.tipoRetorno, decl.linha)
            decl.parametros.forEach {
                conhecido(it.tipo, it.linha)
                variaveis[it.nome] = opaco(it.tipo)
            }
            retorno = opaco(decl.tipoRetorno)
            decl.corpo?.let { bloco(it) }
        }
        programa.inicio?.let {
            variaveis = mutableMapOf()
            retorno = null
            bloco(it.comandos)
        }
    }

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun nomeDe(opaco: String?) = opaco ?: "um valor comum"

    private fun conhecido(tipo: Tipo, linha: Int) {
        val nome = tipo.nomeStruct ?: return
        if (nome !in opacos && nome !in estruturas) erro(linha, "o tipo '$nome' não existe")
        if (nome in opacos && tipo.ehArray) erro(linha, "ainda não há arrays de um tipo opaco")
    }

    private fun opaco(tipo: Tipo): String? = tipo.nomeStruct?.takeIf { it in opacos }

    private fun bloco(comandos: List<No>) {
        val antes = variaveis.toMutableMap()
        comandos.forEach { ver(it) }
        variaveis = antes
    }

    private fun comum(no: No?) {
        if (no == null) return
        val tipo = ver(no) ?: return
        erro(no.linha, "'$tipo' é um tipo opaco: não pode ser usado aqui (para testar, use 'existe')")
    }

    private fun igual(esperado: String?, valor: No) {
        val recebido = ver(valor)
        if (esperado != recebido) erro(valor.linha, "esperado ${nomeDe(esperado)}, mas recebeu ${nomeDe(recebido)}")
    }

    private fun declarar(no: DeclaracaoVariavel) {
        conhecido(no.tipo, no.linha)
        val tipo = opaco(no.tipo)
        no.valorInicial?.let { igual(tipo, it) }
        variaveis[no.nome] = tipo
    }

    /** Devolve o nome do tipo opaco da expressão, ou null. */
    private fun ver(no: No?): String? {
        when (no) {
            null -> {}
            is Identificador -> return variaveis[no.nome]
            is DeclaracaoVariavel -> declarar(no)
            is ComandoDeclaracoes -> no.declaracoes.forEach { declarar(it) }
            is Atribuicao -> {
                val alvo = ver(no.alvo)
                if (no.operador != "=" && alvo != null) erro(no.linha, "'$alvo' é um tipo opaco: não tem contas")
                igual(alvo, no.valor)
            }
            is ChamadaFuncao -> {
                if (no.nome == "existe" && opacos.isNotEmpty() && no.nome !in funcoes) {
                    if (no.argumentos.size != 1 || ver(no.argumentos[0]) == null)
                        erro(no.linha, "'existe' espera um valor de um tipo opaco")
                    return null
                }
                val funcao = funcoes[no.nome]
                if (funcao == null) no.argumentos.forEach { comum(it) }
                else {
                    val usaOpaco = funcao.parametros.any { opaco(it.tipo) != null }
                    if (usaOpaco && funcao.parametros.size != no.argumentos.size)
                        erro(no.linha, "'${no.nome}' espera ${funcao.parametros.size} argumento(s)")
                    no.argumentos.forEachIndexed { i, a ->
                        val p = funcao.parametros.getOrNull(i)
                        if (p == null) comum(a) else igual(opaco(p.tipo), a)
                    }
                    return opaco(funcao.tipoRetorno)
                }
            }
            is OperacaoBinaria -> { comum(no.esquerda); comum(no.direita) }
            is OperacaoUnaria -> comum(no.operando)
            is IncrementoDecremento -> comum(no.alvo)
            is AcessoIndice -> { comum(no.array); comum(no.indice) }
            is AcessoCampo -> comum(no.objeto)
            is ArrayLiteral -> no.valores.forEach { comum(it) }
            is ComandoImprimir -> no.argumentos.forEach { comum(it) }
            is ComandoLer -> comum(no.alvo)
            is ExpressaoComando -> ver(no.expressao)
            is ComandoRetorna -> no.valor?.let { igual(retorno, it) }
            is ComandoSe -> {
                comum(no.condicao)
                bloco(no.entao)
                no.senaoSe.forEach { comum(it.primeiro); bloco(it.segundo) }
                no.senao?.let { bloco(it) }
            }
            is ComandoEscolher -> {
                comum(no.valor)
                no.casos.forEach { comum(it.valor); bloco(it.corpo) }
                no.padrao?.let { bloco(it) }
            }
            is ComandoEnquanto -> { comum(no.condicao); bloco(no.corpo) }
            is ComandoFacaEnquanto -> { bloco(no.corpo); comum(no.condicao) }
            is ComandoPara -> {
                val antes = variaveis.toMutableMap()
                ver(no.inicializacao)
                comum(no.condicao)
                ver(no.incremento)
                bloco(no.corpo)
                variaveis = antes
            }
            is ComandoParaCada -> { comum(no.array); bloco(no.corpo) }
            else -> {}
        }
        return null
    }
}
