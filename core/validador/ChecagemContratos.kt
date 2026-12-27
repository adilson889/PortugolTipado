package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/** Conjunto de inteiros, como intervalos separados e ordenados. */
private typealias Valores = List<LongRange>

private val MINIMO = Int.MIN_VALUE.toLong()
private val MAXIMO = Int.MAX_VALUE.toLong()
private val TODOS: Valores = listOf(MINIMO..MAXIMO)

private fun intervalo(a: Long, b: Long): Valores =
    if (maxOf(a, MINIMO) > minOf(b, MAXIMO)) emptyList() else listOf(maxOf(a, MINIMO)..minOf(b, MAXIMO))

private fun cruzar(a: Valores, b: Valores): Valores =
    a.flatMap { x -> b.flatMap { y -> intervalo(maxOf(x.first, y.first), minOf(x.last, y.last)) } }.sortedBy { it.first }

private fun unir(a: Valores, b: Valores): Valores {
    val saida = mutableListOf<LongRange>()
    for (r in (a + b).sortedBy { it.first }) {
        val ultimo = saida.lastOrNull()
        if (ultimo != null && r.first <= ultimo.last + 1) saida[saida.lastIndex] = ultimo.first..maxOf(ultimo.last, r.last)
        else saida.add(r)
    }
    return saida
}

/**
 * Prova os contratos 'exige' e 'garante'. O que não se consegue provar é erro.
 * Raciocina sobre 'inteiro': comparações com valores fixos e contas com '+', '-' e '*'.
 * Um estado null é um caminho que não se pode alcançar.
 */
class ChecagemContratos(private val fonte: String) {

    private var funcoes = mapOf<String, DeclaracaoFuncao>()
    private var estado: Map<String, Valores>? = emptyMap()
    private var inteiros = mutableSetOf<String>()
    private var atual: DeclaracaoFuncao? = null

    fun validar(programa: Programa, modulos: List<Programa>) {
        funcoes = (modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais)
            .filterIsInstance<DeclaracaoFuncao>().associateBy { it.nome }

        for (funcao in programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>()) {
            validarForma(funcao)
            val corpo = funcao.corpo ?: continue
            atual = funcao
            // um 'altere' é um ponteiro (outro nome pode mudá-lo): nada se prova sobre ele
            inteiros = funcao.parametros.filter { ehInteiro(it.tipo) && !it.ehAlterar }.map { it.nome }.toMutableSet()
            estado = emptyMap()
            funcao.exige.forEach { estado = refinar(estado, it, true) }
            bloco(corpo)
            if (estado != null && funcao.garante.isNotEmpty())
                erro(funcao.linha, "'${funcao.nome}' tem 'garante' mas há um caminho que termina sem 'retorne'")
        }
        programa.inicio?.let {
            atual = null
            inteiros = mutableSetOf()
            estado = emptyMap()
            bloco(it.comandos)
        }
    }

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun ehInteiro(tipo: Tipo) =
        tipo.base == TipoDado.INTEIRO && !tipo.ehArray && !tipo.ehArray2D && tipo.nomeStruct == null

    private fun validarForma(funcao: DeclaracaoFuncao) {
        val parametros = funcao.parametros.filter { ehInteiro(it.tipo) }.map { it.nome }.toSet()
        funcao.exige.forEach { forma(it, parametros, "'exige' só compara parâmetros 'inteiro' com valores fixos") }
        if (funcao.garante.isEmpty()) return
        if (funcao.corpo == null) erro(funcao.linha, "'garante' precisa do corpo da função para ser provado")
        if (!ehInteiro(funcao.tipoRetorno)) erro(funcao.linha, "'garante' só se usa em funções que devolvem 'inteiro'")
        funcao.garante.forEach { forma(it, setOf("resultado"), "'garante' só compara 'resultado' com valores fixos") }
    }

    private fun forma(no: No, nomes: Set<String>, mensagem: String) {
        if (no is OperacaoBinaria && (no.operador == "&&" || no.operador == "||")) {
            forma(no.esquerda, nomes, mensagem)
            forma(no.direita, nomes, mensagem)
        } else if (no is OperacaoUnaria && no.operador == "!") {
            forma(no.operando, nomes, mensagem)
        } else if (comparacao(no)?.first !in nomes) {
            erro(no.linha, mensagem)
        }
    }

    private fun fixo(no: No): Long? = when {
        no is Numero && no.tipo == TipoDado.INTEIRO -> no.valor.toLongOrNull()
        no is OperacaoUnaria && no.operador == "-" -> fixo(no.operando)?.let { -it }
        else -> null
    }

    /** nome -> conjunto em que a comparação é verdadeira. */
    private fun comparacao(no: No): Pair<String, Valores>? {
        if (no !is OperacaoBinaria) return null
        val esquerda = no.esquerda
        val direita = no.direita
        val nome: String
        val k: Long
        var op = no.operador
        if (esquerda is Identificador && fixo(direita) != null) {
            nome = esquerda.nome
            k = fixo(direita)!!
        } else if (direita is Identificador && fixo(esquerda) != null) {
            nome = direita.nome
            k = fixo(esquerda)!!
            op = when (op) { "<" -> ">"; ">" -> "<"; "<=" -> ">="; ">=" -> "<="; else -> op }
        } else return null
        val valores = when (op) {
            "==" -> intervalo(k, k)
            "!=" -> intervalo(MINIMO, k - 1) + intervalo(k + 1, MAXIMO)
            "<" -> intervalo(MINIMO, k - 1)
            "<=" -> intervalo(MINIMO, k)
            ">" -> intervalo(k + 1, MAXIMO)
            ">=" -> intervalo(k, MAXIMO)
            else -> return null
        }
        return nome to valores
    }

    private fun juntar(a: Map<String, Valores>?, b: Map<String, Valores>?): Map<String, Valores>? {
        if (a == null) return b
        if (b == null) return a
        return a.keys.intersect(b.keys).associateWith { unir(a.getValue(it), b.getValue(it)) }
    }

    private fun refinar(e: Map<String, Valores>?, cond: No, verdade: Boolean): Map<String, Valores>? {
        if (e == null) return null
        if (cond is OperacaoUnaria && cond.operador == "!") return refinar(e, cond.operando, !verdade)
        if (cond is OperacaoBinaria && (cond.operador == "&&" || cond.operador == "||")) {
            val ambas = (cond.operador == "&&") == verdade
            return if (ambas) refinar(refinar(e, cond.esquerda, verdade), cond.direita, verdade)
            else juntar(refinar(e, cond.esquerda, verdade), refinar(e, cond.direita, verdade))
        }
        limite(cond, verdade)?.let { (nome, valores) ->
            val novo = cruzar(e[nome] ?: TODOS, valores)
            return if (novo.isEmpty()) null else e + (nome to novo)
        }
        val (nome, valores) = comparacao(cond) ?: return e
        if (nome !in inteiros && nome !in e) return e
        val permitidos = if (verdade) valores else complemento(valores)
        val novo = cruzar(e[nome] ?: TODOS, permitidos)
        return if (novo.isEmpty()) null else e + (nome to novo)
    }

    private fun limite(cond: No, verdade: Boolean): Pair<String, Valores>? {
        if (!verdade || cond !is OperacaoBinaria || (cond.operador != "<" && cond.operador != ">")) return null
        val nome = (cond.esquerda as? Identificador)?.nome?.takeIf { it in inteiros } ?: return null
        val outro = cond.direita
        val inteiro = (outro is Identificador && outro.nome in inteiros) ||
            (outro is ChamadaFuncao && outro.nome == "tamanho_de" && outro.nome !in funcoes)
        if (!inteiro) return null
        return nome to (if (cond.operador == "<") intervalo(MINIMO, MAXIMO - 1) else intervalo(MINIMO + 1, MAXIMO))
    }

    private fun complemento(v: Valores): Valores {
        val saida = mutableListOf<LongRange>()
        var inicio = MINIMO
        for (r in v) {
            saida.addAll(intervalo(inicio, r.first - 1))
            inicio = r.last + 1
        }
        saida.addAll(intervalo(inicio, MAXIMO))
        return saida
    }

    /** Verdade em todos os casos: negar a condição não deixa nenhum valor possível. */
    private fun provado(valores: Map<String, Valores>, cond: No): Boolean {
        val guardados = inteiros
        inteiros = valores.keys.toMutableSet()
        val contrario = refinar(valores, cond, false)
        inteiros = guardados
        return contrario == null
    }

    private fun valorDe(no: No): Valores {
        fixo(no)?.let { return intervalo(it, it) }
        if (no is Identificador) return estado?.get(no.nome) ?: TODOS
        if (no is ChamadaFuncao) {
            var e: Map<String, Valores>? = mapOf("resultado" to TODOS)
            val guardados = inteiros
            inteiros = mutableSetOf("resultado")
            funcoes[no.nome]?.garante?.forEach { e = refinar(e, it, true) }
            inteiros = guardados
            return e?.get("resultado") ?: TODOS
        }
        if (no is OperacaoUnaria && no.operador == "-") return calcular("-", intervalo(0, 0), valorDe(no.operando))
        if (no is OperacaoBinaria && no.operador in listOf("+", "-", "*"))
            return calcular(no.operador, valorDe(no.esquerda), valorDe(no.direita))
        if (no is OperacaoUnaria && no.operador == "~")
            return calcular("-", calcular("-", intervalo(0, 0), valorDe(no.operando)), intervalo(1, 1))
        if (no is OperacaoBinaria && no.operador in listOf("&", "|", "^", "<<", ">>"))
            return bits(no.operador, valorDe(no.esquerda), valorDe(no.direita))
        return TODOS
    }

    private fun naoNegativo(v: Valores) = v.isNotEmpty() && v.first().first >= 0

    private fun bits(operador: String, a: Valores, b: Valores): Valores {
        if (a.isEmpty() || b.isEmpty()) return TODOS
        val x = a.last().last
        val y = b.last().last
        return when (operador) {
            "&" -> if (naoNegativo(a) && naoNegativo(b)) intervalo(0, minOf(x, y))
                else if (naoNegativo(a)) intervalo(0, x) else if (naoNegativo(b)) intervalo(0, y) else TODOS
            "|", "^" -> if (!naoNegativo(a) || !naoNegativo(b)) TODOS
                else intervalo(0, (java.lang.Long.highestOneBit(maxOf(x, y)) shl 1) - 1)
            else -> {
                if (!naoNegativo(a) || !naoNegativo(b) || y > 31) return TODOS
                val menor = a.first().first
                if (operador == ">>") intervalo(menor shr y.toInt(), x shr b.first().first.toInt())
                else if (x > (MAXIMO shr y.toInt())) TODOS
                else intervalo(menor shl b.first().first.toInt(), x shl y.toInt())
            }
        }
    }

    private fun deslocamento(no: OperacaoBinaria) {
        if (estado == null) return
        val casas = valorDe(no.direita)
        if (!naoNegativo(casas) || casas.last().last > 31)
            erro(no.linha, "não está provado que o deslocamento fica entre 0 e 31")
        if (no.semSinal) return // sem sinal, os bits que saem perdem-se: é o esperado
        val valor = valorDe(no.esquerda)
        if (!naoNegativo(valor)) erro(no.linha, "não está provado que o valor deslocado não é negativo")
        if (no.operador == "<<" && valor.last().last > (MAXIMO shr casas.last().last.toInt()))
            erro(no.linha, "não está provado que este '<<' não estoura o 'inteiro'")
    }

    /** Se a conta puder estourar o 'inteiro', nada se sabe sobre o resultado. */
    private fun calcular(operador: String, a: Valores, b: Valores): Valores {
        if (a == TODOS || b == TODOS || a.size * b.size > 32) return TODOS
        var saida: Valores = emptyList()
        for (x in a) for (y in b) {
            val pontas = when (operador) {
                "+" -> listOf(x.first + y.first, x.last + y.last)
                "-" -> listOf(x.first - y.last, x.last - y.first)
                else -> listOf(x.first * y.first, x.first * y.last, x.last * y.first, x.last * y.last)
            }
            val menor = pontas.minOf { it }
            val maior = pontas.maxOf { it }
            if (menor < MINIMO || maior > MAXIMO) return TODOS
            saida = unir(saida, listOf(menor..maior))
        }
        return saida
    }

    private fun contem(v: Valores, n: Long) = v.any { n in it }

    private fun provadoSemEstouro(resultado: Valores) = resultado.isNotEmpty() && resultado != TODOS

    private fun segura(operador: String, a: No, b: No): Boolean = when (operador) {
        "+", "-", "*" -> provadoSemEstouro(calcular(operador, valorDe(a), valorDe(b)))
        // só 'mínimo / -1' estoura
        "/", "%" -> !contem(valorDe(b), -1) || !contem(valorDe(a), MINIMO)
        else -> false
    }

    private fun naoZero(no: No) = cruzar(valorDe(no), intervalo(0, 0)).isEmpty()

    private fun esquecer(nome: String) { estado = estado?.minus(nome) }

    private fun chamada(no: ChamadaFuncao) {
        no.argumentos.forEach { ver(it) }
        val funcao = funcoes[no.nome] ?: return
        if (estado != null && funcao.exige.isNotEmpty()) {
            val valores = funcao.parametros.zip(no.argumentos)
                .filter { ehInteiro(it.first.tipo) }
                .associate { it.first.nome to valorDe(it.second) }
            if (funcao.exige.any { !provado(valores, it) }) {
                erro(no.linha, "'${no.nome}' exige uma condição que não está provada aqui (testa o valor com 'se' antes de chamar)")
            }
        }
        funcao.parametros.zip(no.argumentos).forEach { (p, a) ->
            if (p.ehAlterar && a is Identificador) esquecer(a.nome)
        }
    }

    private fun declarar(no: DeclaracaoVariavel) {
        no.valorInicial?.let { ver(it) }
        val valor = if (no.ehConservada) null else no.valorInicial?.let { valorDe(it) }
        esquecer(no.nome)
        if (ehInteiro(no.tipo)) {
            inteiros.add(no.nome)
            if (valor != null) estado = estado?.plus(no.nome to valor)
        } else inteiros.remove(no.nome)
    }

    private fun bloco(comandos: List<No>) {
        val inteirosAntes = inteiros.toMutableSet()
        val locais = mutableSetOf<String>()
        for (comando in comandos) {
            if (comando is DeclaracaoVariavel) locais.add(comando.nome)
            if (comando is ComandoDeclaracoes) comando.declaracoes.forEach { locais.add(it.nome) }
            ver(comando)
        }
        locais.forEach { esquecer(it) }
        inteiros = inteirosAntes
    }

    /** Antes de um ciclo, nada se sabe sobre o que ele altera. */
    private fun alterados(no: Any?, nomes: MutableSet<String>) {
        fun alvo(a: No?) { if (a is Identificador) nomes.add(a.nome) }
        fun todos(l: List<No>?) { l?.forEach { alterados(it, nomes) } }
        when (no) {
            is Atribuicao -> { alvo(no.alvo); alterados(no.valor, nomes) }
            is IncrementoDecremento -> alvo(no.alvo)
            is ComandoLer -> alvo(no.alvo)
            is ChamadaFuncao -> {
                funcoes[no.nome]?.parametros?.zip(no.argumentos)?.forEach { (p, a) -> if (p.ehAlterar) alvo(a) }
                todos(no.argumentos)
            }
            is DeclaracaoVariavel -> alterados(no.valorInicial, nomes)
            is ComandoDeclaracoes -> todos(no.declaracoes)
            is OperacaoBinaria -> { alterados(no.esquerda, nomes); alterados(no.direita, nomes) }
            is OperacaoUnaria -> alterados(no.operando, nomes)
            is ExpressaoComando -> alterados(no.expressao, nomes)
            is ComandoImprimir -> todos(no.argumentos)
            is ComandoRetorna -> alterados(no.valor, nomes)
            is AcessoIndice -> { alterados(no.array, nomes); alterados(no.indice, nomes) }
            is AcessoCampo -> alterados(no.objeto, nomes)
            is ArrayLiteral -> todos(no.valores)
            is ComandoSe -> {
                alterados(no.condicao, nomes); todos(no.entao); todos(no.senao)
                no.senaoSe.forEach { alterados(it.primeiro, nomes); todos(it.segundo) }
            }
            is ComandoEscolher -> { alterados(no.valor, nomes); no.casos.forEach { todos(it.corpo) }; todos(no.padrao) }
            is ComandoEnquanto -> { alterados(no.condicao, nomes); todos(no.corpo) }
            is ComandoFacaEnquanto -> { alterados(no.condicao, nomes); todos(no.corpo) }
            is ComandoPara -> {
                alterados(no.inicializacao, nomes); alterados(no.condicao, nomes)
                alterados(no.incremento, nomes); todos(no.corpo)
            }
            is ComandoParaCada -> todos(no.corpo)
        }
    }

    private fun temPare(comandos: List<No>): Boolean = comandos.any { c ->
        c is ComandoDispensar ||
            (c is ComandoSe && (temPare(c.entao) || c.senaoSe.any { temPare(it.segundo) } || temPare(c.senao.orEmpty()))) ||
            (c is ComandoEscolher && (c.casos.any { temPare(it.corpo) } || temPare(c.padrao.orEmpty())))
    }

    private fun ciclo(no: No, cond: No?, corpo: List<No>, incremento: No? = null, condNoFim: Boolean = false) {
        val nomes = mutableSetOf<String>()
        alterados(no, nomes)
        nomes.forEach { esquecer(it) }
        val entrada = estado
        if (!condNoFim && cond != null) {
            ver(cond)
            estado = refinar(estado, cond, true)
        }
        bloco(corpo)
        estado = entrada
        // no incremento a condição ainda vale para o que o corpo não alterou
        if (!condNoFim && cond != null) {
            val noCorpo = mutableSetOf<String>()
            corpo.forEach { alterados(it, noCorpo) }
            val comCondicao = refinar(entrada, cond, true)
            estado = comCondicao?.filterKeys { it !in noCorpo }
        }
        ver(incremento)
        if (condNoFim) ver(cond)
        estado = if (cond == null || temPare(corpo)) entrada else refinar(entrada, cond, false)
    }

    private fun ver(no: No?) {
        when (no) {
            null -> return
            is DeclaracaoVariavel -> declarar(no)
            is ComandoDeclaracoes -> no.declaracoes.forEach { declarar(it) }
            is Atribuicao -> {
                ver(no.valor)
                val alvo = no.alvo
                if ((no.operador == "/=" || no.operador == "%=") && estado != null) no.divisorProvado = naoZero(no.valor)
                if (no.operador != "=" && estado != null) no.semEstouro = segura(no.operador.dropLast(1), alvo, no.valor)
                if (alvo is Identificador) {
                    val valor = when (no.operador) {
                        "=" -> valorDe(no.valor)
                        "+=", "-=", "*=" -> calcular(no.operador.take(1), valorDe(alvo), valorDe(no.valor))
                        else -> TODOS
                    }
                    esquecer(alvo.nome)
                    if (alvo.nome in inteiros) estado = estado?.plus(alvo.nome to valor)
                } else ver(alvo)
            }
            is IncrementoDecremento -> {
                val alvo = no.alvo
                if (estado != null) no.semEstouro =
                    provadoSemEstouro(calcular(no.operador.take(1), valorDe(alvo), intervalo(1, 1)))
                if (alvo is Identificador) {
                    val valor = calcular(no.operador.take(1), valorDe(alvo), intervalo(1, 1))
                    esquecer(alvo.nome)
                    if (alvo.nome in inteiros) estado = estado?.plus(alvo.nome to valor)
                } else ver(alvo)
            }
            is ComandoLer -> (no.alvo as? Identificador)?.let { esquecer(it.nome) } ?: ver(no.alvo)
            is ChamadaFuncao -> chamada(no)
            is OperacaoBinaria -> {
                ver(no.esquerda)
                if (no.operador == "&&" || no.operador == "||") {
                    val antes = estado
                    estado = refinar(estado, no.esquerda, no.operador == "&&")
                    ver(no.direita)
                    estado = antes
                    val mudados = mutableSetOf<String>()
                    alterados(no.direita, mudados)
                    mudados.forEach { esquecer(it) }
                } else {
                    ver(no.direita)
                    if ((no.operador == "/" || no.operador == "%") && estado != null) no.divisorProvado = naoZero(no.direita)
                    if (no.operador == "<<" || no.operador == ">>") deslocamento(no)
                    if (estado != null) no.semEstouro = segura(no.operador, no.esquerda, no.direita)
                }
            }
            is OperacaoUnaria -> {
                ver(no.operando)
                if (no.operador == "-" && estado != null) no.semEstouro = !contem(valorDe(no.operando), MINIMO)
            }
            is AcessoIndice -> { ver(no.array); ver(no.indice) }
            is AcessoCampo -> ver(no.objeto)
            is ArrayLiteral -> no.valores.forEach { ver(it) }
            is ComandoImprimir -> no.argumentos.forEach { ver(it) }
            is ExpressaoComando -> ver(no.expressao)
            is ComandoRetorna -> {
                ver(no.valor)
                val funcao = atual
                val valor = no.valor
                if (estado != null && funcao != null && funcao.garante.isNotEmpty()) {
                    if (valor == null || funcao.garante.any { !provado(mapOf("resultado" to valorDe(valor)), it) }) {
                        erro(no.linha, "não está provado que este 'retorne' cumpre o 'garante' de '${funcao.nome}'")
                    }
                }
                estado = null
            }
            is ComandoDispensar, is ComandoIgnorar -> estado = null
            is ComandoSe -> {
                ver(no.condicao)
                val entrada = estado
                estado = refinar(entrada, no.condicao, true)
                bloco(no.entao)
                var saida = estado
                var resto = refinar(entrada, no.condicao, false)
                for (par in no.senaoSe) {
                    estado = resto
                    ver(par.primeiro)
                    estado = refinar(resto, par.primeiro, true)
                    bloco(par.segundo)
                    saida = juntar(saida, estado)
                    resto = refinar(resto, par.primeiro, false)
                }
                estado = resto
                no.senao?.let { bloco(it) }
                estado = juntar(saida, estado)
            }
            is ComandoEscolher -> {
                ver(no.valor)
                val nomes = mutableSetOf<String>()
                alterados(no, nomes)
                nomes.forEach { esquecer(it) }
                val entrada = estado
                no.casos.forEach { estado = entrada; bloco(it.corpo) }
                no.padrao?.let { estado = entrada; bloco(it) }
                estado = entrada
            }
            is ComandoEnquanto -> ciclo(no, no.condicao, no.corpo)
            is ComandoFacaEnquanto -> ciclo(no, no.condicao, no.corpo, condNoFim = true)
            is ComandoPara -> {
                val antes = inteiros.toMutableSet()
                ver(no.inicializacao)
                ciclo(ComandoPara(null, no.condicao, no.incremento, no.corpo, no.linha), no.condicao, no.corpo, no.incremento)
                (no.inicializacao as? DeclaracaoVariavel)?.let { esquecer(it.nome) }
                inteiros = antes
            }
            is ComandoParaCada -> {
                ver(no.array)
                esquecer(no.nomeElemento)
                val antes = inteiros.toMutableSet()
                inteiros.remove(no.nomeElemento)
                ciclo(no, null, no.corpo)
                inteiros = antes
            }
            is LeiaCampo -> (no.alvo as? Identificador)?.let { esquecer(it.nome) }
            else -> return
        }
    }
}
