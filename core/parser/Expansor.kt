package co.adilson889.typec.parser

import co.adilson889.typec.ast.*

/**
 * Reescreve o que é só açúcar antes de validar: 'adie' é copiado para cada saída
 * do bloco e 'valor.metodo()' passa a 'Tipo_metodo(valor)'.
 */
class Expansor(private val fonte: String, private val nomeArquivo: String) {
    private val estruturas = HashMap<String, DeclaracaoStruct>()
    private var tipos = HashMap<String, Tipo>()
    private var enumeracoes = listOf<DeclaracaoEnum>()
    private var listas = HashSet<String>()
    private var temporarios = 0
    private var testeAtual: String? = null
    private val adiados = mutableListOf<ChamadaFuncao>()
    private var marcaCiclo = 0
    private var marcaDispensa = 0
    private var retorno = Tipo(TipoDado.INTEIRO)
    private var falivel = false
    private var permitida: No? = null // a única chamada com 'tente' aceite neste comando
    private val nomesDeErro = mutableListOf<String>()

    fun expandir(p: Programa): Programa {
        p.declaracoesGlobais.filterIsInstance<DeclaracaoStruct>().forEach { estruturas[it.nome] = it }
        enumeracoes = p.declaracoesGlobais.filterIsInstance<DeclaracaoEnum>()
        val globais = p.declaracoesGlobais.map { d ->
            if (d is DeclaracaoVariavel && d.valorInicial != null) tabela(d)
            else if (d is DeclaracaoFuncao && d.corpo != null) {
                tipos = HashMap()
                d.parametros.forEach { tipos[it.nome] = it.tipo }
                retorno = d.tipoRetorno
                falivel = d.falivel
                testeAtual = d.teste
                listas = d.parametros.filter { it.ehLista }.map { it.nome }.toHashSet()
                if (falivel && (retorno.ehArray || retorno.nomeStruct != null ||
                        retorno.base == TipoDado.TEXTO || retorno.base == TipoDado.TEMPO)
                ) erro("uma função 'falivel' só devolve um número, caractere, lógico ou 'vazio'", d.linha)
                if (falivel && d.garante.isNotEmpty()) erro("'garante' ainda não se usa numa função 'falivel'", d.linha)
                val corpo = bloco(d.corpo)
                val devolveValor = retorno.base != TipoDado.VAZIO || retorno.nomeStruct != null
                if (devolveValor && corpo.lastOrNull()?.let { devolve(it) } != true) {
                    val saidas = if (falivel) "'retorne' ou 'falhe'" else "'retorne'"
                    erro("'${d.nome}' tem de acabar em $saidas em todos os caminhos", d.linha)
                }
                d.copy(corpo = corpo)
            } else d
        }
        tipos = HashMap()
        retorno = Tipo(TipoDado.INTEIRO)
        falivel = false
        testeAtual = null
        listas = HashSet()
        val inicio = p.inicio?.let { it.copy(comandos = bloco(it.comandos)) }
        return p.copy(declaracoesGlobais = globais, inicio = inicio)
    }

    /** Constante global: só valores fixos, e o tamanho fica sempre conhecido. */
    private fun tabela(d: DeclaracaoVariavel): DeclaracaoVariavel {
        val t = d.tipo
        val proibidos = setOf(TipoDado.TEXTO, TipoDado.VAZIO, TipoDado.TEMPO)
        if (t.nomeStruct != null || t.ehArray2D || t.base in proibidos)
            erro("uma constante global só guarda números, caracteres ou lógicos, simples ou em array", d.linha)
        val valores = if (t.ehArray) (d.valorInicial as? ArrayLiteral)?.valores
            ?: erro("a tabela '${d.nome}' escreve-se com '{ ... }'", d.linha)
            else listOf(d.valorInicial!!)
        for (v in valores) {
            val base = if (v is OperacaoUnaria && v.operador == "-") v.operando else v
            val serve = when (t.base) {
                TipoDado.CARACTERE -> v is Caractere
                TipoDado.LOGICO -> v is Logico
                TipoDado.REAL, TipoDado.DUPLO, TipoDado.DUPLO_LONGO -> base is Numero
                else -> base is Numero && base.tipo == TipoDado.INTEIRO && cabe(t.base, base, v !== base)
            }
            if (!serve) erro("em '${d.nome}' há um valor que não é fixo ou não cabe no tipo", d.linha)
        }
        if (!t.ehArray) return d
        if (valores.isEmpty() || (t.tamanhoFixo != null && t.tamanhoFixo < valores.size))
            erro("o tamanho de '${d.nome}' não bate com os valores", d.linha)
        return d.copy(tipo = t.copy(tamanhoFixo = t.tamanhoFixo ?: valores.size))
    }

    private fun cabe(tipo: TipoDado, n: Numero, negativo: Boolean): Boolean {
        val v = (n.valor.toLongOrNull() ?: return false) * (if (negativo) -1 else 1)
        return when (tipo) {
            TipoDado.OCTETO -> v in 0..255
            TipoDado.INTEIRO_CURTO -> v in -32768..32767
            TipoDado.INTEIRO -> v in Int.MIN_VALUE..Int.MAX_VALUE
            TipoDado.INTEIRO_POSITIVO -> v in 0..0xFFFFFFFFL
            else -> true
        }
    }

    private fun erro(mensagem: String, linha: Int): Nothing = throw ErroSintatico(mensagem, linha, fonte, nomeArquivo)

    private fun bloco(comandos: List<No>): List<No> {
        val base = adiados.size
        val antes = HashMap(tipos)
        val listasAntes = HashSet(listas)
        val saida = mutableListOf<No>()
        val fila = ArrayDeque(comandos)
        while (fila.isNotEmpty()) {
            var c = fila.removeFirst()
            val acrescente = ((c as? ExpressaoComando)?.expressao as? ChamadaFuncao)?.takeIf {
                it.nome == ".acrescente" && (it.argumentos[0] as? Identificador)?.nome in listas
            }
            if (acrescente != null) {
                acrescentar(acrescente, fila)
                continue
            }
            val fim = (((c as? ComandoPara)?.condicao as? OperacaoBinaria)?.direita as? ChamadaFuncao)?.takeIf { it.nome == "@fim" }
            if (fim != null) {
                val para = c as ComandoPara
                var limite = fim.argumentos[0]
                if (limite !is Numero) {
                    val nome = "tc_fim${++temporarios}"
                    val tipo = (para.inicializacao as DeclaracaoVariavel).tipo
                    saida.add(comando(DeclaracaoVariavel(tipo, nome, limite, c.linha)))
                    limite = Identificador(nome, c.linha)
                }
                c = para.copy(condicao = (para.condicao as OperacaoBinaria).copy(direita = limite))
            }
            if (c is ExpressaoComando && c.expressao is ChamadaFuncao && c.expressao.nome == "@adie") {
                adiados.add(expr(c.expressao.argumentos[0]) as ChamadaFuncao)
                continue
            }
            val tente = when (c) {
                is DeclaracaoVariavel -> c.valorInicial
                is ExpressaoComando -> c.expressao
                else -> null
            } as? ChamadaFuncao
            var tratar: ComandoSe? = null
            if (tente != null && tente.tentada) {
                val limpa = tente.copy(senao = null, nomeErro = null)
                c = if (c is DeclaracaoVariavel) c.copy(valorInicial = limpa) else ExpressaoComando(limpa, c.linha)
                permitida = limpa
                tratar = tratamento(tente, c is DeclaracaoVariavel)
            }
            var novo = comando(c)
            permitida = null
            if (tratar != null) {
                saida.add(novo)
                val nome = tente!!.nomeErro
                if (nome != null) nomesDeErro.add(nome)
                val se = comando(tratar) as ComandoSe
                if (nome != null) nomesDeErro.removeAt(nomesDeErro.size - 1)
                if (c is DeclaracaoVariavel && se.entao.lastOrNull()?.let { termina(it) } != true)
                    erro("o bloco do 'senao' tem de sair (retorne, falhe, pare ou continue): senão '${c.nome}' ficava sem valor", se.linha)
                novo = se
            }
            when {
                novo is ComandoRetorna && adiados.isNotEmpty() -> {
                    val valor = novo.valor
                    if (valor == null || (valor is ChamadaFuncao && valor.nome == "@falhe") || valor is Numero || valor is Logico || valor is Caractere || valor is Texto) {
                        saida.addAll(saidas(0, novo.linha))
                        saida.add(novo)
                    } else {
                        saida.add(DeclaracaoVariavel(retorno, "tc_ret", valor, novo.linha))
                        saida.addAll(saidas(0, novo.linha))
                        saida.add(ComandoRetorna(Identificador("tc_ret", novo.linha), novo.linha))
                    }
                }
                novo is ComandoDispensar -> { saida.addAll(saidas(marcaDispensa, novo.linha)); saida.add(novo) }
                novo is ComandoIgnorar -> { saida.addAll(saidas(marcaCiclo, novo.linha)); saida.add(novo) }
                else -> saida.add(novo)
            }
        }
        if (saida.lastOrNull()?.let { termina(it) || devolve(it) } != true) {
            saida.addAll(saidas(base, saida.lastOrNull()?.linha ?: 0))
        }
        while (adiados.size > base) adiados.removeAt(adiados.size - 1)
        tipos = antes
        listas = listasAntes
        return saida
    }

    /** 'v.acrescente(x)': cresce a lista e guarda x na posição nova. */
    private fun acrescentar(c: ChamadaFuncao, fila: ArrayDeque<No>) {
        val l = c.linha
        if (c.argumentos.size != 2) erro("'acrescente' recebe um valor", l)
        val lista = c.argumentos[0] as Identificador
        var valor = c.argumentos[1]
        val novos = mutableListOf<No>()
        if (valor !is Numero && valor !is Identificador && valor !is Caractere && valor !is Logico) {
            val nome = "tc_item${++temporarios}"
            novos.add(DeclaracaoVariavel(tipos.getValue(lista.nome).copy(ehArray = false), nome, valor, l))
            valor = Identificador(nome, l)
        }
        novos.add(ExpressaoComando(ChamadaFuncao("@crescer", listOf(lista), l), l))
        val posicao = AcessoIndice(lista, ChamadaFuncao("@ultimo", listOf(lista), l), l)
        novos.add(ExpressaoComando(Atribuicao(posicao, "=", valor, l), l))
        novos.asReversed().forEach { fila.addFirst(it) }
    }

    private fun tratamento(t: ChamadaFuncao, declara: Boolean): ComandoSe {
        val l = t.linha
        val oErro = ChamadaFuncao("@erro", emptyList(), l)
        val corpo = if (t.senao != null) {
            listOf(DeclaracaoVariavel(Tipo(TipoDado.TEXTO), t.nomeErro!!, oErro, l, true)) + t.senao
        } else {
            if (!falivel) erro("falta o 'senao (erro) { ... }': só uma função 'falivel' pode passar o erro a quem a chamou", l)
            listOf(ComandoRetorna(ChamadaFuncao("@falhe", listOf(oErro), l), l))
        }
        return ComandoSe(ChamadaFuncao("@falhou", emptyList(), l), corpo, emptyList(), null, l)
    }

    private fun falha(c: ComandoRetorna) {
        val valor = c.valor as? ChamadaFuncao
        if (valor?.nome == "@falhe") {
            if (!falivel) erro("'falhe' só dentro de uma função 'falivel'", c.linha)
            val m = valor.argumentos[0]
            val serve = m is Texto || (m is ChamadaFuncao && m.nome == "@erro") ||
                (m is Identificador && m.nome in nomesDeErro)
            if (!serve) erro("'falhe' leva um texto fixo ou o erro recebido no 'senao'", c.linha)
        } else if (falivel) {
            if (retorno.base == TipoDado.VAZIO && c.valor != null) erro("esta função não devolve valor", c.linha)
            if (retorno.base != TipoDado.VAZIO && c.valor == null) erro("falta o valor no 'retorne'", c.linha)
        }
    }

    private fun saidas(desde: Int, linha: Int): List<No> =
        adiados.subList(desde, adiados.size).reversed().map { ExpressaoComando(it, it.linha) }

    private fun termina(c: No): Boolean = when (c) {
        is ComandoRetorna, is ComandoDispensar, is ComandoIgnorar -> true
        is ComandoSe -> c.senao != null &&
            (listOf(c.entao, c.senao) + c.senaoSe.map { it.segundo }).all { b -> b.lastOrNull()?.let { termina(it) } == true }
        else -> false
    }

    /** Verdadeiro se depois deste comando nunca se chega à linha seguinte. */
    private fun devolve(c: No): Boolean {
        fun acaba(b: List<No>) = b.lastOrNull()?.let { devolve(it) } == true
        return when (c) {
            is ComandoRetorna -> true
            is ComandoSe -> c.senao != null && acaba(c.entao) && acaba(c.senao) && c.senaoSe.all { acaba(it.segundo) }
            is ComandoEscolher -> c.casos.none { temPare(it.corpo) } && if (c.padrao != null) {
                !temPare(c.padrao) && acaba(c.padrao)
            } else cobreEnum(c) && c.casos.lastOrNull()?.let { acaba(it.corpo) } == true
            is ComandoEnquanto -> sempre(c.condicao) && !temPare(c.corpo)
            is ComandoFacaEnquanto -> acaba(c.corpo) && !temPare(c.corpo) || sempre(c.condicao) && !temPare(c.corpo)
            is ComandoPara -> (c.condicao == null || sempre(c.condicao)) && !temPare(c.corpo)
            else -> false
        }
    }

    private fun sempre(condicao: No) = condicao is Logico && condicao.valor

    /** Há um 'pare' que sai deste ciclo ou 'escolha' (os de dentro de outros não contam). */
    private fun temPare(b: List<No>): Boolean = b.any { c ->
        c is ComandoDispensar || (c is ComandoSe &&
            (temPare(c.entao) || c.senaoSe.any { temPare(it.segundo) } || c.senao?.let { temPare(it) } == true))
    }

    private fun cobreEnum(c: ComandoEscolher): Boolean {
        val usados = c.casos.mapNotNull { (it.valor as? Identificador)?.nome }.toSet()
        return enumeracoes.any { usados.containsAll(it.valores) }
    }

    private fun declarar(nome: String, tipo: Tipo, linha: Int) {
        if (adiados.any { a -> a.argumentos.any { it is Identificador && it.nome == nome } }) {
            erro("'$nome' é usado por um 'adie' ativo: não declare outra variável com o mesmo nome", linha)
        }
        tipos[nome] = tipo
    }

    private fun <T> dentroDeCiclo(analise: () -> T): T {
        val c = marcaCiclo
        val d = marcaDispensa
        marcaCiclo = adiados.size
        marcaDispensa = adiados.size
        val resultado = analise()
        marcaCiclo = c
        marcaDispensa = d
        return resultado
    }

    private fun variavel(d: DeclaracaoVariavel): DeclaracaoVariavel {
        val valor = d.valorInicial?.let { expr(it) }
        declarar(d.nome, d.tipo, d.linha)
        if (valor is ChamadaFuncao && valor.nome == "@lista") listas.add(d.nome) else listas.remove(d.nome)
        return d.copy(valorInicial = valor)
    }

    private fun comando(c: No): No = when (c) {
        is DeclaracaoVariavel -> variavel(c)
        is ComandoDeclaracoes -> c.copy(declaracoes = c.declaracoes.map { variavel(it) })
        is ComandoImprimir -> c.copy(argumentos = c.argumentos.map { expr(it) })
        is ComandoLer -> c.copy(alvo = expr(c.alvo))
        is ComandoRetorna -> { falha(c); c.copy(valor = c.valor?.let { expr(it) }) }
        is ExpressaoComando -> c.copy(expressao = expr(c.expressao))
        is ComandoSe -> c.copy(
            condicao = expr(c.condicao),
            entao = bloco(c.entao),
            senaoSe = c.senaoSe.map { Par(expr(it.primeiro), bloco(it.segundo)) },
            senao = c.senao?.let { bloco(it) }
        )
        is ComandoEnquanto -> c.copy(condicao = expr(c.condicao), corpo = dentroDeCiclo { bloco(c.corpo) })
        is ComandoFacaEnquanto -> c.copy(corpo = dentroDeCiclo { bloco(c.corpo) }, condicao = expr(c.condicao))
        is ComandoPara -> {
            val antes = HashMap(tipos)
            val novo = c.copy(
                inicializacao = c.inicializacao?.let { comando(it) },
                condicao = c.condicao?.let { expr(it) },
                incremento = c.incremento?.let { comando(it) },
                corpo = dentroDeCiclo { bloco(c.corpo) }
            )
            tipos = antes
            novo
        }
        is ComandoParaCada -> {
            val array = expr(c.array)
            val antes = HashMap(tipos)
            declarar(c.nomeElemento, c.tipoElemento, c.linha)
            val novo = c.copy(array = array, corpo = dentroDeCiclo { bloco(c.corpo) })
            tipos = antes
            novo
        }
        is ComandoEscolher -> {
            val valor = expr(c.valor)
            val d = marcaDispensa
            marcaDispensa = adiados.size
            val casos = c.casos.map { it.copy(valor = expr(it.valor), corpo = bloco(it.corpo)) }
            val padrao = c.padrao?.let { bloco(it) }
            marcaDispensa = d
            c.copy(valor = valor, casos = casos, padrao = padrao)
        }
        else -> expr(c)
    }

    private fun expr(e: No): No = when (e) {
        is OperacaoBinaria -> e.copy(esquerda = expr(e.esquerda), direita = expr(e.direita))
        is OperacaoUnaria -> e.copy(operando = expr(e.operando))
        is Atribuicao -> e.copy(alvo = expr(e.alvo), valor = expr(e.valor))
        is IncrementoDecremento -> e.copy(alvo = expr(e.alvo))
        is AcessoIndice -> e.copy(array = expr(e.array), indice = expr(e.indice))
        is AcessoCampo -> e.copy(objeto = expr(e.objeto))
        is ArrayLiteral -> e.copy(valores = e.valores.map { expr(it) })
        is ChamadaFuncao -> if (e.nome == "@reprovado") reprovado(e) else {
            if (e.nome == ".acrescente") erro("'acrescente' só numa lista criada aqui, numa linha sozinha", e.linha)
            if (e.tentada && e !== permitida)
                erro("'tente' só no valor de uma variável nova ou numa linha sozinha", e.linha)
            val argumentos = e.argumentos.map { expr(it) }
            if (!e.nome.startsWith(".")) e.copy(argumentos = argumentos) else {
                val estrutura = tipoDe(argumentos[0])?.takeIf { !it.ehArray }?.nomeStruct
                    ?: erro("só uma estrutura tem métodos: não dá para chamar '${e.nome.drop(1)}' aqui", e.linha)
                e.copy(nome = "${estrutura}_${e.nome.drop(1)}", argumentos = argumentos)
            }
        }
        else -> e
    }

    private fun reprovado(e: ChamadaFuncao): No {
        val teste = testeAtual ?: erro("'confirme' só dentro de um bloco 'teste'", e.linha)
        return ChamadaFuncao("@reprovado", listOf(Texto(teste, e.linha)), e.linha)
    }

    private fun tipoDe(e: No): Tipo? = when (e) {
        is Identificador -> tipos[e.nome]
        is AcessoIndice -> tipoDe(e.array)?.copy(ehArray = false)
        is AcessoCampo -> tipoDe(e.objeto)?.nomeStruct?.let { s -> estruturas[s]?.campos?.find { it.nome == e.campo }?.tipo }
        else -> null
    }
}
