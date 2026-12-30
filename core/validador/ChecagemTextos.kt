package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/**
 * Um 'texto' escrito em memória local (sem valor, ou alvo de leia/copie/junte) morre no fim do bloco.
 * Nada que viva mais tempo pode ficar a apontar para ele.
 * 'nivel' 0 = vive para além da função; quanto maior, mais depressa morre.
 */
class ChecagemTextos(private val fonte: String, private val conferirLiterais: Boolean = true) {

    private class Variavel(val tipo: Tipo, val nivel: Int, val parametro: Boolean, var conteudo: Int = 0)

    private var funcoes = mapOf<String, DeclaracaoFuncao>()
    private var estruturas = mapOf<String, DeclaracaoStruct>()
    private var variaveis = mutableMapOf<String, Variavel>()
    private var escritos = setOf<String>()
    private var nivel = 0
    private var retorno: Tipo? = null
    private var constantes = mapOf<String, Tipo>()

    fun validar(programa: Programa, modulos: List<Programa>) {
        val globais = modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais
        constantes = globais.filterIsInstance<DeclaracaoVariavel>().associate { it.nome to it.tipo }
        funcoes = globais.filterIsInstance<DeclaracaoFuncao>().associateBy { it.nome }
        estruturas = globais.filterIsInstance<DeclaracaoStruct>().associateBy { it.nome }
        for (f in programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>()) {
            val corpo = f.corpo ?: continue
            retorno = f.tipoRetorno
            variaveis = f.parametros.associate { it.nome to Variavel(it.tipo, 0, true) }.toMutableMap()
            corpoDe(corpo)
        }
        programa.inicio?.let {
            retorno = null
            variaveis = mutableMapOf()
            corpoDe(it.comandos)
        }
    }

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun temTexto(t: Tipo, vistas: Set<String> = emptySet()): Boolean {
        val nome = t.nomeStruct ?: return t.base == TipoDado.TEXTO
        if (nome in vistas) return false
        return estruturas[nome]?.campos?.any { temTexto(it.tipo, vistas + nome) } == true
    }

    private fun raiz(no: No): String? = when (no) {
        is Identificador -> no.nome
        is AcessoIndice -> raiz(no.array)
        is AcessoCampo -> raiz(no.objeto)
        else -> null
    }

    /** Até onde vive aquilo para que a expressão aponta. */
    private fun vida(no: No?): Int = when (no) {
        is Identificador -> variaveis[no.nome]?.conteudo ?: 0
        is AcessoIndice -> vida(no.array)
        is AcessoCampo -> vida(no.objeto)
        is ArrayLiteral -> no.valores.maxOfOrNull { vida(it) } ?: 0
        // uma função pode devolver um dos textos que recebe
        is ChamadaFuncao -> no.argumentos.maxOfOrNull { vida(it) } ?: 0
        else -> 0
    }

    /** O destino passa a apontar para algo com vida 'v': só se não viver mais do que isso. */
    private fun guardar(destino: No, v: Int, linha: Int) {
        if (v == 0) return
        val nome = raiz(destino) ?: return
        val variavel = variaveis[nome] ?: return
        if (variavel.nivel < v)
            erro(linha, "'$nome' vive mais tempo do que o texto que ia guardar: declara o texto no mesmo bloco ou num de fora")
        variavel.conteudo = maxOf(variavel.conteudo, v)
    }

    private fun tipoDe(no: No): Tipo? = when (no) {
        is Identificador -> variaveis[no.nome]?.tipo ?: constantes[no.nome]
        is AcessoCampo -> tipoDe(no.objeto)?.nomeStruct?.let { estruturas[it] }?.campos?.find { it.nome == no.campo }?.tipo
        is AcessoIndice -> tipoDe(no.array)?.copy(ehArray = false, ehArray2D = false)
        else -> null
    }

    /** O que vai entre chavetas tem de bater com a estrutura: senão o C sai errado. */
    private fun conferirLiteral(destino: Tipo, valor: No, linha: Int) {
        val simples = !destino.ehArray && !destino.ehArray2D
        val nome = destino.nomeStruct
        if (valor is ArrayLiteral) {
            if (!simples) {
                val elemento = destino.copy(ehArray = destino.ehArray2D, ehArray2D = false, tamanhoFixo = destino.tamanhoFixo2, tamanhoFixo2 = null)
                valor.valores.forEach { conferirLiteral(elemento, it, linha) }
                return
            }
            val campos = estruturas[nome]?.campos ?: erro(linha, "as chavetas só servem para arrays e estruturas")
            if (valor.valores.size != campos.size)
                erro(linha, "a estrutura '$nome' tem ${campos.size} campo(s) e recebeu ${valor.valores.size}")
            campos.zip(valor.valores).forEach { (campo, v) -> conferirLiteral(campo.tipo, v, linha) }
            return
        }
        val origem = when (valor) {
            is Numero -> Tipo(valor.tipo)
            is Texto -> Tipo(TipoDado.TEXTO)
            is Caractere -> Tipo(TipoDado.CARACTERE)
            is Logico -> Tipo(TipoDado.LOGICO)
            else -> tipoDe(valor)
        } ?: return
        val reais = setOf(TipoDado.REAL, TipoDado.DUPLO, TipoDado.DUPLO_LONGO)
        val outros = setOf(TipoDado.TEXTO, TipoDado.CARACTERE, TipoDado.LOGICO)
        val serve = simples && nome == origem.nomeStruct && (nome != null || destino.base == origem.base ||
            (destino.base !in outros && origem.base !in outros && (destino.base in reais || origem.base !in reais)))
        if (!serve) erro(linha, "um valor entre chavetas não é do tipo do campo ou do elemento")
    }

    private fun exigirEscrevivel(no: No, linha: Int) {
        val t = tipoDe(no)
        val linha2D = no is AcessoIndice && tipoDe(no.array)?.ehArray2D == true
        if (t?.ehArray == true || t?.ehArray2D == true || linha2D)
            erro(linha, "'escreva' não aceita um array inteiro: escreve um elemento de cada vez, com um índice ou 'para cada'")
    }

    private fun exigirMemoria(destino: No, linha: Int) {
        val nome = (destino as? Identificador)?.nome ?: return
        val variavel = variaveis[nome] ?: return
        if (variavel.parametro && variavel.tipo.base == TipoDado.TEXTO)
            erro(linha, "o parâmetro '$nome' não tem memória própria: usa um 'texto' local")
    }

    private fun declarar(no: DeclaracaoVariavel) {
        no.valorInicial?.let { ver(it) }
        (no.valorInicial as? ArrayLiteral)?.takeIf { conferirLiterais }?.let { conferirLiteral(no.tipo, it, no.linha) }
        val variavel = Variavel(no.tipo, nivel, false)
        val inicial = if (temTexto(no.tipo)) vida(no.valorInicial) else 0
        val buffer = no.tipo.base == TipoDado.TEXTO && no.tipo.nomeStruct == null &&
            (no.valorInicial == null || no.nome in escritos)
        variavel.conteudo = if (buffer) nivel else inicial
        variaveis[no.nome] = variavel
    }

    private fun corpoDe(comandos: List<No>) {
        escritos = comandos.flatMap { destinosDeEscrita(it) }.toSet()
        nivel = 0
        bloco(comandos)
    }

    private fun destinosDeEscrita(no: No): List<String> {
        val aqui = when {
            no is ComandoLer -> listOfNotNull((no.alvo as? Identificador)?.nome)
            no is ChamadaFuncao && no.nome !in funcoes && (no.nome == "copie" || no.nome == "junte") ->
                listOfNotNull((no.argumentos.firstOrNull() as? Identificador)?.nome)
            else -> emptyList()
        }
        return aqui + filhos(no).flatMap { destinosDeEscrita(it) }
    }

    private fun bloco(comandos: List<No>) {
        val antes = variaveis.toMutableMap()
        nivel++
        comandos.forEach { ver(it) }
        nivel--
        variaveis = antes
    }

    // duas voltas: o que se guarda no fim do ciclo conta no início da volta seguinte
    private fun ciclo(volta: () -> Unit) = repeat(2) { volta() }

    private fun chamada(no: ChamadaFuncao) {
        no.argumentos.forEach { ver(it) }
        val funcao = funcoes[no.nome]
        if (funcao == null) {
            if (no.nome == "copie" || no.nome == "junte") no.argumentos.firstOrNull()?.let { exigirMemoria(it, no.linha) }
            return
        }
        val pares = funcao.parametros.zip(no.argumentos)
        val v = pares.filter { temTexto(it.first.tipo) }.maxOfOrNull { vida(it.second) } ?: 0
        pares.filter { (p, _) -> temTexto(p.tipo) && (p.ehAlterar || (p.tipo.ehArray && !p.ehConstante)) }
            .forEach { guardar(it.second, v, no.linha) }
    }

    private fun ver(no: No) {
        when (no) {
            is DeclaracaoVariavel -> declarar(no)
            is ComandoDeclaracoes -> no.declaracoes.forEach { declarar(it) }
            is Atribuicao -> {
                ver(no.valor)
                ver(no.alvo)
                if (tipoDe(no.alvo)?.let { temTexto(it) } != true) return
                // escrever num parâmetro 'altere' ou num array recebido chega a quem chamou
                guardar(no.alvo, vida(no.valor), no.linha)
            }
            is ComandoImprimir -> no.argumentos.forEach { ver(it); exigirEscrevivel(it, no.linha) }
            is ComandoLer -> { ver(no.alvo); exigirMemoria(no.alvo, no.linha) }
            is ChamadaFuncao -> chamada(no)
            is ComandoRetorna -> no.valor?.let {
                ver(it)
                if (retorno?.let { t -> temTexto(t) } == true && vida(it) > 0)
                    erro(no.linha, "este texto é local e deixa de existir quando a função termina")
            }
            is ComandoSe -> {
                ver(no.condicao)
                bloco(no.entao)
                no.senaoSe.forEach { ver(it.primeiro); bloco(it.segundo) }
                no.senao?.let { bloco(it) }
            }
            is ComandoEscolher -> {
                ver(no.valor)
                no.casos.forEach { bloco(it.corpo) }
                no.padrao?.let { bloco(it) }
            }
            is ComandoEnquanto -> ciclo { ver(no.condicao); bloco(no.corpo) }
            is ComandoFacaEnquanto -> ciclo { bloco(no.corpo); ver(no.condicao) }
            is ComandoPara -> {
                val antes = variaveis.toMutableMap()
                nivel++
                no.inicializacao?.let { ver(it) }
                ciclo {
                    no.condicao?.let { ver(it) }
                    bloco(no.corpo)
                    no.incremento?.let { ver(it) }
                }
                nivel--
                variaveis = antes
            }
            is ComandoParaCada -> {
                val antes = variaveis.toMutableMap()
                nivel++
                variaveis[no.nomeElemento] = Variavel(no.tipoElemento, nivel, false, vida(no.array))
                ciclo { bloco(no.corpo) }
                nivel--
                variaveis = antes
            }
            else -> filhos(no).forEach { ver(it) }
        }
    }
}
