package co.adilson889.typec.interpretador

import co.adilson889.typec.ast.*
import co.adilson889.typec.graficos.ErroGrafico
import co.adilson889.typec.graficos.Graficos
import co.adilson889.typec.graficos.LibGraficos
import co.adilson889.typec.interfaceui.ErroInterface
import co.adilson889.typec.interfaceui.Interface
import co.adilson889.typec.interfaceui.LibInterface
import kotlin.math.*

/**
* Interpretador da AST do PortugolTipado. Não gera C nem depende de gcc/NDK —
* executa a árvore diretamente em Kotlin, no mesmo espírito do
* SuperMontador/shmiJS usado no Chorty/Edu.
*
* Usado exclusivamente para alimentar o Preview (mostrar o que o
* programa produziria ao rodar). O C gerado pelo Transpilador continua
* sendo o produto final de verdade.
*/

// ---------------------------------------------------------------------
// Saída do interpretador: uma lista de linhas de texto (o que teria
// sido impresso), ou um erro de execução se algo falhar no meio.
// ---------------------------------------------------------------------

sealed class ResultadoExecucao {
    data class Sucesso(val saida: String) : ResultadoExecucao()
    data class Erro(val mensagem: String, val linha: Int) : ResultadoExecucao()
    // Nao e erro do programa: o Preview parou a execucao por seguranca (ex: limite de passos)
    data class Interrompido(val mensagem: String, val linha: Int, val saida: String) : ResultadoExecucao()
}

class ErroExecucao(mensagem: String, val linha: Int) : Exception(mensagem)

/** Aviso (nao erro): a execucao foi interrompida por seguranca, mas o programa pode estar certo. */
class AvisoExecucao(mensagem: String, val linha: Int) : Exception(mensagem)

/** Fonte de entrada para o comando leia(): implementação real pausa e
*  espera o usuário digitar na janela flutuante (suspend function). */
interface FonteEntrada {
    suspend fun pedirValor(promptLinha: Int): String
}

// ---------------------------------------------------------------------
// Valor em tempo de execução (o que uma variável guarda de fato
// enquanto o interpretador roda)
// ---------------------------------------------------------------------

sealed class Valor {
    data class Inteiro(val v: Long) : Valor()
    data class Decimal(val v: Double) : Valor()
    data class Texto(val v: String) : Valor()
    data class Caractere(val v: Char) : Valor()
    data class Logico(val v: Boolean) : Valor()
    data class Array(val itens: MutableList<Valor>) : Valor()
    data class Struct(val nomeTipo: String, val campos: MutableMap<String, Valor>) : Valor()
    object Vazio : Valor()
}

// Sinal interno usado para propagar 'retorne' através da recursão de execução de comandos
private class SinalRetorno(val valor: Valor) : RuntimeException()
private class SinalFalha(val mensagem: String) : RuntimeException()
private object SinalDispensar : RuntimeException()
private object SinalIgnorar : RuntimeException()

// ---------------------------------------------------------------------
// Ambiente: pilha de escopos (mapa nome -> Valor), mais referências
// para simular 'altere' (aponta para a caixa da variável original)
// ---------------------------------------------------------------------

private class Caixa(var valor: Valor)

private class Ambiente {
    private val escopos = mutableListOf<MutableMap<String, Caixa>>(mutableMapOf())

    fun entrarEscopo() = escopos.add(mutableMapOf())
    fun sairEscopo() = escopos.removeAt(escopos.size - 1)

    fun declarar(nome: String, valor: Valor) {
        escopos.last()[nome] = Caixa(valor)
    }

    fun declararComCaixa(nome: String, caixa: Caixa) {
        escopos.last()[nome] = caixa
    }

    fun caixaDe(nome: String): Caixa? {
        for (i in escopos.indices.reversed()) {
            escopos[i][nome]?.let { return it }
        }
        return null
    }

    fun obter(nome: String): Valor = caixaDe(nome)?.valor ?: Valor.Vazio

    fun atribuir(nome: String, valor: Valor) {
        caixaDe(nome)?.let { it.valor = valor }
    }
}

class Interpretador(
    private val fonteEntrada: FonteEntrada? = null,
    private val aoImprimir: ((String) -> Unit)? = null, // callback opcional, chamado a cada escreva() com a saída acumulada até agora
    private val graficos: Graficos? = null, // implementação de UI para 'inclua graficos' (ex: GraficosCanvas no Preview); null = sem suporte gráfico neste host
    private val interfaceUi: Interface? = null, // implementação de 'inclua interface'
    private val limitePassos: Int = 2_000_000 // o APK pode alargar o limite de execução
) {

    // Estado da biblioteca 'interface' (por quadro)
    private var janelaAberta = false
    private var componentesNoQuadro = 0
    private val idsDoQuadro = mutableSetOf<String>()

    private val saida = StringBuilder()
    private val funcoes = mutableMapOf<String, DeclaracaoFuncao>()
    private val structs = mutableMapOf<String, DeclaracaoStruct>()
    private val valoresEnum = mutableMapOf<String, Long>()
    private val conservadas = java.util.IdentityHashMap<DeclaracaoVariavel, Caixa>()

    private var passos = 0
    private var ultimoErro: String? = null // o que o último 'tente' apanhou
    private val tabelas = mutableMapOf<String, Caixa>() // constantes globais com valor
    private val elementosDeLista = java.util.IdentityHashMap<MutableList<Valor>, Tipo>()

    private fun novoAmbiente() = Ambiente().also { a -> tabelas.forEach { a.declararComCaixa(it.key, it.value) } }

    suspend fun executar(programa: Programa, modulos: List<Programa> = emptyList()): ResultadoExecucao {
        saida.clear()
        funcoes.clear()
        structs.clear()
        valoresEnum.clear()
        conservadas.clear()
        tabelas.clear()
        elementosDeLista.clear()
        ultimoErro = null
        for (decl in modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais) {
            if (decl is DeclaracaoEnum) decl.valores.forEachIndexed { i, v -> valoresEnum[v] = i.toLong() }
        }
        passos = 0
        janelaAberta = false
        componentesNoQuadro = 0
        idsDoQuadro.clear()

        // Módulos incluídos via 'inclua "arquivo"': registados primeiro, para que o
        // programa principal possa redefinir um nome sem conflito.
        for (modulo in modulos) {
            for (decl in modulo.declaracoesGlobais) {
                when (decl) {
                    is DeclaracaoFuncao -> funcoes[decl.nome] = decl
                    is DeclaracaoStruct -> structs[decl.nome] = decl
                    else -> {}
                }
            }
        }

        for (decl in programa.declaracoesGlobais) {
            when (decl) {
                is DeclaracaoFuncao -> funcoes[decl.nome] = decl
                is DeclaracaoStruct -> structs[decl.nome] = decl
                else -> {}
            }
        }

        val bloco = programa.inicio
        if (bloco == null) {
            // Módulo puro (sem 'inicio()') — nada para o Preview rodar.
            return ResultadoExecucao.Sucesso("")
        }
        return try {
            for (decl in modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais) {
                if (decl is DeclaracaoVariavel && decl.valorInicial != null) {
                    tabelas[decl.nome] = Caixa(completar(ajustarAoTipo(avaliar(decl.valorInicial, Ambiente()), decl.tipo), decl.tipo))
                }
            }
            for (teste in programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>().filter { it.teste != null }) {
                chamarFuncao(ChamadaFuncao(teste.nome, emptyList(), teste.linha), novoAmbiente())
                saida.append("teste ${teste.teste}: ok\n")
                aoImprimir?.invoke(saida.toString())
            }
            val ambiente = novoAmbiente()
            for (comando in bloco.comandos) {
                executarComando(comando, ambiente)
            }
            ResultadoExecucao.Sucesso(saida.toString())
        } catch (e: ErroExecucao) {
            ResultadoExecucao.Erro(e.message ?: "erro desconhecido", e.linha)
        } catch (e: AvisoExecucao) {
            ResultadoExecucao.Interrompido(e.message ?: "execução interrompida", e.linha, saida.toString())
        } catch (e: SinalRetorno) {
            // retorno solto no nível de inicio() não deveria ocorrer, mas não é fatal
            ResultadoExecucao.Sucesso(saida.toString())
        } catch (e: StackOverflowError) {
            ResultadoExecucao.Erro("recursão infinita ou profunda demais", 0)
        }
    }

    private fun contarPasso(linha: Int) {
        passos++
        if (passos > limitePassos) {
            throw AvisoExecucao(
                "o programa executou muitos passos seguidos sem desenhar nem fazer pausa e foi interrompido para não travar o app (possível loop infinito)",
                linha
            )
        }
    }

    // -------------------------------------------------------------
    // Comandos
    // -------------------------------------------------------------

    private suspend fun executarComando(comando: No, ambiente: Ambiente) {
        contarPasso(comando.linha)
        when (comando) {
            is DeclaracaoVariavel -> {
                val guardada = conservadas[comando]
                if (guardada != null) {
                    ambiente.declararComCaixa(comando.nome, guardada)
                    return
                }
                val inicial = comando.valorInicial
                val valor = if (inicial is ChamadaFuncao && inicial.nome == "@lista") {
                    val itens = mutableListOf<Valor>()
                    elementosDeLista[itens] = comando.tipo.copy(ehArray = false)
                    Valor.Array(itens)
                } else if (comando.tipo.ehArray && inicial is ChamadaFuncao && inicial.nome == "aloque") {
                    val n = (avaliar(inicial.argumentos[0], ambiente) as Valor.Inteiro).v.toInt()
                    if (n <= 0) throw ErroExecucao("'aloque' precisa de um tamanho maior que zero", comando.linha)
                    Valor.Array(MutableList(n) { valorPadrao(comando.tipo.copy(ehArray = false)) })
                } else if (inicial is LeiaCampo && inicial.alvo == null) {
                    // inteiro x = leia("id"): le o campo do HTML (biblioteca 'interface')
                    lerCampoNaDeclaracao(inicial, comando.tipo, ambiente)
                } else if (inicial != null) {
                    val v = copiar(avaliar(inicial, ambiente))
                    // Se o tipo declarado é struct e o valor veio como {} (ArrayLiteral),
                    // converte para Valor.Struct usando a ordem dos campos declarados.
                    if (comando.tipo.nomeStruct != null && !comando.tipo.ehArray && v is Valor.Array) {
                        converterParaStruct(comando.tipo.nomeStruct, v)
                    } else {
                        completar(ajustarAoTipo(v, comando.tipo), comando.tipo)
                    }
                } else {
                    valorPadrao(comando.tipo)
                }
                ambiente.declarar(comando.nome, valor)
                if (comando.ehConservada) conservadas[comando] = ambiente.caixaDe(comando.nome)!!
            }
            is ComandoImprimir -> {
                for (arg in comando.argumentos) {
                    val v = avaliar(arg, ambiente)
                    saida.append(formatarValor(v))
                }
                aoImprimir?.invoke(saida.toString())
            }
            is ComandoLer -> {
                val alvo = comando.alvo
                val atual = avaliar(alvo, ambiente)
                var textoDigitado = fonteEntrada?.pedirValor(comando.linha) ?: "0"
                if (atual is Valor.Texto) {
                    // A leitura no C rejeita linhas que não caibam no texto local.
                    // A aplicação e o APK voltam a pedir a entrada.
                    while (textoDigitado.toByteArray(Charsets.UTF_8).size >= 256) {
                        if (fonteEntrada == null)
                            throw ErroExecucao("O texto introduzido é demasiado comprido.", comando.linha)
                        textoDigitado = fonteEntrada.pedirValor(comando.linha)
                    }
                }
                atribuirValorEm(alvo, converterTextoParaTipo(textoDigitado, atual), ambiente)
            }
            is ComandoRetorna -> {
                val v = comando.valor?.let { avaliar(it, ambiente) } ?: Valor.Vazio
                throw SinalRetorno(v)
            }
            is ComandoSe -> {
                if (verdadeiro(avaliar(comando.condicao, ambiente))) {
                    executarBloco(comando.entao, ambiente)
                    return
                }
                for (par in comando.senaoSe) {
                    if (verdadeiro(avaliar(par.primeiro, ambiente))) {
                        executarBloco(par.segundo, ambiente)
                        return
                    }
                }
                comando.senao?.let { executarBloco(it, ambiente) }
            }
            is ComandoEnquanto -> {
                while (verdadeiro(avaliar(comando.condicao, ambiente))) {
                    contarPasso(comando.linha)
                    try {
                        executarBloco(comando.corpo, ambiente)
                    } catch (s: SinalDispensar) {
                        break
                    } catch (s: SinalIgnorar) {
                        continue
                    }
                }
            }
            is ComandoFacaEnquanto -> {
                do {
                    contarPasso(comando.linha)
                    try {
                        executarBloco(comando.corpo, ambiente)
                    } catch (s: SinalDispensar) {
                        break
                    } catch (s: SinalIgnorar) {
                        // 'continue' no faca: segue para a avaliacao da condicao
                    }
                } while (verdadeiro(avaliar(comando.condicao, ambiente)))
            }
            is ComandoDeclaracoes -> comando.declaracoes.forEach { executarComando(it, ambiente) }
            is ComandoPara -> {
                ambiente.entrarEscopo()
                try {
                    comando.inicializacao?.let { executarComando(it, ambiente) }
                    while (comando.condicao == null || verdadeiro(avaliar(comando.condicao, ambiente))) {
                        contarPasso(comando.linha)
                        try {
                            executarBloco(comando.corpo, ambiente)
                        } catch (s: SinalDispensar) {
                            break
                        } catch (s: SinalIgnorar) {
                            // segue para o incremento mesmo assim
                        }
                        comando.incremento?.let { executarComando(it, ambiente) }
                    }
                } finally {
                    ambiente.sairEscopo()
                }
            }
            is ComandoParaCada -> {
                val arrayValor = avaliar(comando.array, ambiente)
                val itens = (arrayValor as? Valor.Array)?.itens ?: mutableListOf()
                for (item in itens) {
                    contarPasso(comando.linha)
                    ambiente.entrarEscopo()
                    ambiente.declarar(comando.nomeElemento, copiar(item))
                    try {
                        executarBloco(comando.corpo, ambiente)
                    } catch (s: SinalDispensar) {
                        ambiente.sairEscopo()
                        break
                    } catch (s: SinalIgnorar) {
                        // continua pro próximo item
                    }
                    ambiente.sairEscopo()
                }
            }
            is ComandoDispensar -> throw SinalDispensar
            is ComandoIgnorar -> throw SinalIgnorar
            is ComandoEscolher -> {
                val valor = avaliar(comando.valor, ambiente)
                var executou = false
                for (caso in comando.casos) {
                    val valorCaso = avaliar(caso.valor, ambiente)
                    if (valoresIguais(valor, valorCaso)) {
                        executou = true
                    }
                    if (executou) {
                        try {
                            executarBloco(caso.corpo, ambiente)
                        } catch (s: SinalDispensar) {
                            return
                        }
                    }
                }
                if (!executou && comando.padrao != null) {
                    try {
                        executarBloco(comando.padrao, ambiente)
                    } catch (s: SinalDispensar) {
                        return
                    }
                }
            }
            is Atribuicao -> executarAtribuicao(comando, ambiente)
            is IncrementoDecremento -> {
                incrementar(comando, ambiente)
            }
            is ExpressaoComando -> avaliar(comando.expressao, ambiente)
            is Componente -> executarComponente(comando, ambiente)
            else -> {}
        }
    }

    private suspend fun executarBloco(comandos: List<No>, ambiente: Ambiente) {
        ambiente.entrarEscopo()
        try {
            for (c in comandos) executarComando(c, ambiente)
        } finally {
            ambiente.sairEscopo()
        }
    }

    /** Como no C: o que o valor inicial não preenche num array fica a zeros. */
    private fun completar(v: Valor, tipo: Tipo): Valor {
        if (v !is Valor.Array || !(tipo.ehArray || tipo.ehArray2D)) return v
        val elemento = if (tipo.ehArray2D)
            tipo.copy(ehArray2D = false, ehArray = true, tamanhoFixo = tipo.tamanhoFixo2, tamanhoFixo2 = null)
        else tipo.copy(ehArray = false, tamanhoFixo = null)
        while (v.itens.size < (tipo.tamanhoFixo ?: 0)) v.itens.add(valorPadrao(elemento))
        for (i in v.itens.indices) {
            v.itens[i] = if (!elemento.ehArray && elemento.nomeStruct != null && v.itens[i] is Valor.Inteiro)
                valorPadrao(elemento) else completar(v.itens[i], elemento)
        }
        return v
    }

    private fun inteiroDe(v: Valor) = (v as? Valor.Inteiro)?.v ?: 0L

    private fun valorPadrao(tipo: Tipo): Valor {
    if (tipo.ehArray) {
        val tamanho = tipo.tamanhoFixo ?: 0
        val tipoElemento = tipo.copy(ehArray = false, tamanhoFixo = null)
        return Valor.Array(MutableList(tamanho) { valorPadrao(tipoElemento) })
    }
    if (tipo.nomeStruct != null) return valorStructPadrao(tipo.nomeStruct)
    return when (tipo.base) {
        TipoDado.TEXTO -> Valor.Texto("")
        TipoDado.CARACTERE -> Valor.Caractere(' ')
        TipoDado.LOGICO -> Valor.Logico(false)
        TipoDado.REAL, TipoDado.DUPLO, TipoDado.DUPLO_LONGO -> Valor.Decimal(0.0)
        else -> Valor.Inteiro(0)
    }
}

    private fun valorStructPadrao(nomeStruct: String): Valor {
        val decl = structs[nomeStruct] ?: return Valor.Vazio
        val campos = mutableMapOf<String, Valor>()
        for (campo in decl.campos) campos[campo.nome] = valorPadrao(campo.tipo)
        return Valor.Struct(nomeStruct, campos)
    }

    /** Converte um Valor.Array (vindo do literal {}) para Valor.Struct,
    *  usando a ordem dos campos declarados na struct (mesma lógica do
    *  inicializador posicional do C: {"Ana", 25} -> nome="Ana", idade=25). */
    private fun converterParaStruct(nomeStruct: String, valores: Valor.Array): Valor {
        val decl = structs[nomeStruct] ?: return valores
        val campos = mutableMapOf<String, Valor>()
        for (i in decl.campos.indices) {
            val campoDecl = decl.campos[i]
            val valorBruto = valores.itens.getOrNull(i)
            campos[campoDecl.nome] = when {
                valorBruto == null -> valorPadrao(campoDecl.tipo)
                // Campo array de struct com sub-literal aninhado {8, 9, 7}
                campoDecl.tipo.ehArray && valorBruto is Valor.Array -> ajustarAoTipo(valorBruto, campoDecl.tipo)
                // Campo que é outra struct aninhada
                campoDecl.tipo.nomeStruct != null && valorBruto is Valor.Array ->
                converterParaStruct(campoDecl.tipo.nomeStruct, valorBruto)
                else -> ajustarAoTipo(copiar(valorBruto), campoDecl.tipo)
            }
        }
        return Valor.Struct(nomeStruct, campos)
    }

    // -------------------------------------------------------------
    // Atribuição (considera índice de array e campo de struct como alvo)
    // -------------------------------------------------------------

    private suspend fun executarAtribuicao(atr: Atribuicao, ambiente: Ambiente) {
        val valorNovo = avaliar(atr.valor, ambiente)
        val valorFinal = if (atr.operador == "=") {
            valorNovo
        } else {
            val atual = avaliar(atr.alvo, ambiente)
            aplicarOperadorComposto(atr.operador, atual, valorNovo)
        }
        atribuirValorEm(atr.alvo, valorFinal, ambiente)
    }

    private suspend fun atribuirValorEm(alvo: No, valor: Valor, ambiente: Ambiente) {
        when (alvo) {
            is Identificador -> ambiente.atribuir(alvo.nome, comoDestino(valor, ambiente.caixaDe(alvo.nome)?.valor))
            is AcessoIndice -> {
                val arrayValor = avaliar(alvo.array, ambiente) as? Valor.Array ?: return
                val indice = (avaliar(alvo.indice, ambiente) as? Valor.Inteiro)?.v?.toInt() ?: return
                if (indice in arrayValor.itens.indices) arrayValor.itens[indice] = comoDestino(valor, arrayValor.itens[indice])
            }
            is AcessoCampo -> {
                val objetoValor = avaliar(alvo.objeto, ambiente) as? Valor.Struct ?: return
                objetoValor.campos[alvo.campo] = comoDestino(valor, objetoValor.campos[alvo.campo])
            }
            else -> {}
        }
    }

    private fun aplicarOperadorComposto(operador: String, atual: Valor, novo: Valor): Valor {
        val op = operador.dropLast(1) // "+=" -> "+"
        return aplicarOperadorBinario(op, atual, novo, 0)
    }

    // -------------------------------------------------------------
    // Avaliação de expressões
    // -------------------------------------------------------------

    private suspend fun avaliar(expressao: No, ambiente: Ambiente): Valor {
        contarPasso(expressao.linha)
        return when (expressao) {
            is Numero -> if (expressao.tipo == TipoDado.INTEIRO) {
                Valor.Inteiro(expressao.valor.toLong())
            } else {
                Valor.Decimal(expressao.valor.toDouble())
            }
            is Texto -> Valor.Texto(resolverEscapes(expressao.valor))
            is Caractere -> Valor.Caractere(expressao.valor)
            is Logico -> Valor.Logico(expressao.valor)
            is Identificador -> when {
                expressao.nome in valoresEnum -> Valor.Inteiro(valoresEnum.getValue(expressao.nome))
                expressao.nome == "PI" && ambiente.caixaDe("PI") == null -> Valor.Decimal(PI)
                expressao.nome == "E" && ambiente.caixaDe("E") == null -> Valor.Decimal(E)
                // Constantes de LibGraficos (TECLA_ESC etc.) so existem como Long no Kotlin
                // do lado da biblioteca -- nao sao variaveis do Ambiente, resolvidas aqui direto.
                LibGraficos.ehConstante(expressao.nome) ->
                    Valor.Inteiro(LibGraficos.constantes.getValue(expressao.nome).valor)
                else -> ambiente.obter(expressao.nome)
            }
            is OperacaoBinaria -> {
                val esq = avaliar(expressao.esquerda, ambiente)
                if (expressao.operador == "&&" && !verdadeiro(esq)) return Valor.Logico(false)
                if (expressao.operador == "||" && verdadeiro(esq)) return Valor.Logico(true)
                val dir = avaliar(expressao.direita, ambiente)
                // Chegou aqui: '&&' com esquerda verdadeira ou '||' com esquerda falsa,
                // logo o resultado e a veracidade da direita.
                if (expressao.operador == "&&" || expressao.operador == "||") return Valor.Logico(verdadeiro(dir))
                aplicarOperadorBinario(expressao.operador, esq, dir, expressao.linha)
            }
            is OperacaoUnaria -> {
                val v = avaliar(expressao.operando, ambiente)
                when (expressao.operador) {
                    "!" -> Valor.Logico(!verdadeiro(v))
                    "~" -> Valor.Inteiro((v as Valor.Inteiro).v.inv())
                    "-" -> when (v) {
                        is Valor.Inteiro -> Valor.Inteiro(-v.v)
                        is Valor.Decimal -> Valor.Decimal(-v.v)
                        else -> v
                    }
                    else -> v
                }
            }
            is ChamadaFuncao -> chamarFuncao(expressao, ambiente)
            is LeiaCampo -> avaliarLeiaCampo(expressao, ambiente)
            is AcessoIndice -> {
                val arrayValor = avaliar(expressao.array, ambiente) as? Valor.Array
                ?: throw ErroExecucao("tentou acessar índice de algo que não é array", expressao.linha)
                val indice = (avaliar(expressao.indice, ambiente) as? Valor.Inteiro)?.v?.toInt()
                ?: throw ErroExecucao("índice inválido", expressao.linha)
                if (indice !in arrayValor.itens.indices) {
                    throw ErroExecucao("índice $indice fora dos limites do array (tamanho ${arrayValor.itens.size})", expressao.linha)
                }
                arrayValor.itens[indice]
            }
            is AcessoCampo -> {
                val objetoValor = avaliar(expressao.objeto, ambiente) as? Valor.Struct
                ?: throw ErroExecucao("tentou acessar campo de algo que não é struct", expressao.linha)
                objetoValor.campos[expressao.campo] ?: Valor.Vazio
            }
            is ArrayLiteral -> Valor.Array(expressao.valores.map { copiar(avaliar(it, ambiente)) }.toMutableList())
            is Atribuicao -> { executarAtribuicao(expressao, ambiente); avaliar(expressao.alvo, ambiente) }
            is IncrementoDecremento -> incrementar(expressao, ambiente)
            else -> Valor.Vazio
        }
    }

    private suspend fun incrementar(expr: IncrementoDecremento, ambiente: Ambiente): Valor {
        val passo = if (expr.operador == "++") 1 else -1
        val novo = when (val v = avaliar(expr.alvo, ambiente)) {
            is Valor.Decimal -> Valor.Decimal(v.v + passo)
            is Valor.Inteiro -> Valor.Inteiro(v.v + passo)
            else -> Valor.Inteiro(passo.toLong())
        }
        atribuirValorEm(expr.alvo, novo, ambiente)
        return novo
    }

    private fun copiar(v: Valor): Valor = when (v) {
        is Valor.Struct -> Valor.Struct(v.nomeTipo, v.campos.mapValuesTo(mutableMapOf()) { copiarCampo(it.value) })
        else -> v
    }

    // arrays dentro de estruturas são copiados com elas, como no C
    private fun copiarCampo(v: Valor): Valor = when (v) {
        is Valor.Array -> Valor.Array(v.itens.mapTo(mutableListOf()) { copiarCampo(it) })
        else -> copiar(v)
    }

    private fun ajustarAoTipo(v: Valor, tipo: Tipo): Valor {
        if (v is Valor.Array && tipo.ehArray) {
            val elemento = tipo.copy(ehArray = false, ehArray2D = false)
            for (i in v.itens.indices) {
                val item = v.itens[i]
                v.itens[i] = if (item is Valor.Array && tipo.ehArray2D) ajustarAoTipo(item, tipo.copy(ehArray2D = false))
                    else if (item is Valor.Array && tipo.nomeStruct != null) converterParaStruct(tipo.nomeStruct, item)
                    else ajustarAoTipo(item, elemento)
            }
            return v
        }
        if (tipo.nomeStruct != null) return v
        return when (tipo.base) {
            TipoDado.REAL, TipoDado.DUPLO, TipoDado.DUPLO_LONGO ->
                if (v is Valor.Inteiro) Valor.Decimal(v.v.toDouble()) else v
            TipoDado.INTEIRO, TipoDado.INTEIRO_LONGO, TipoDado.INTEIRO_CURTO,
            TipoDado.INTEIRO_POSITIVO, TipoDado.INTEIRO_GIGANTE, TipoDado.OCTETO ->
                if (v is Valor.Decimal) Valor.Inteiro(v.v.toLong()) else v
            else -> v
        }
    }

    private fun comoDestino(novo: Valor, atual: Valor?): Valor = when {
        atual is Valor.Decimal && novo is Valor.Inteiro -> Valor.Decimal(novo.v.toDouble())
        atual is Valor.Inteiro && novo is Valor.Decimal -> Valor.Inteiro(novo.v.toLong())
        else -> copiar(novo)
    }

    // -------------------------------------------------------------
    // Operadores binários
    // -------------------------------------------------------------

    private fun aplicarOperadorBinario(op: String, esq: Valor, dir: Valor, linha: Int): Valor {
        // Concatenação de texto com '+'
        if (op == "+" && (esq is Valor.Texto || dir is Valor.Texto)) {
            return Valor.Texto(formatarValor(esq) + formatarValor(dir))
        }

        if (esq is Valor.Inteiro && dir is Valor.Inteiro) {
            return when (op) {
                "+" -> Valor.Inteiro(esq.v + dir.v)
                "-" -> Valor.Inteiro(esq.v - dir.v)
                "*" -> Valor.Inteiro(esq.v * dir.v)
                "/" -> {
                    if (dir.v == 0L) throw ErroExecucao("divisão por zero", linha)
                    Valor.Inteiro(esq.v / dir.v)
                }
                "&" -> Valor.Inteiro(esq.v and dir.v)
                "|" -> Valor.Inteiro(esq.v or dir.v)
                "^" -> Valor.Inteiro(esq.v xor dir.v)
                "<<" -> Valor.Inteiro(esq.v shl dir.v.toInt())
                ">>" -> Valor.Inteiro(esq.v shr dir.v.toInt())
                "%" -> {
                    if (dir.v == 0L) throw ErroExecucao("divisão por zero (resto)", linha)
                    Valor.Inteiro(esq.v % dir.v)
                }
                "==" -> Valor.Logico(esq.v == dir.v)
                "!=" -> Valor.Logico(esq.v != dir.v)
                ">" -> Valor.Logico(esq.v > dir.v)
                "<" -> Valor.Logico(esq.v < dir.v)
                ">=" -> Valor.Logico(esq.v >= dir.v)
                "<=" -> Valor.Logico(esq.v <= dir.v)
                else -> Valor.Vazio
            }
        }

        // Qualquer combinação envolvendo decimal cai para double
        val e = paraDouble(esq)
        val d = paraDouble(dir)
        return when (op) {
            "+" -> Valor.Decimal(e + d)
            "-" -> Valor.Decimal(e - d)
            "*" -> Valor.Decimal(e * d)
            "/" -> Valor.Decimal(e / d)
            "==" -> Valor.Logico(e == d)
            "!=" -> Valor.Logico(e != d)
            ">" -> Valor.Logico(e > d)
            "<" -> Valor.Logico(e < d)
            ">=" -> Valor.Logico(e >= d)
            "<=" -> Valor.Logico(e <= d)
            else -> Valor.Vazio
        }
    }

    private fun paraDouble(v: Valor): Double = when (v) {
        is Valor.Inteiro -> v.v.toDouble()
        is Valor.Decimal -> v.v
        else -> 0.0
    }

    private fun verdadeiro(v: Valor): Boolean = when (v) {
        is Valor.Logico -> v.v
        is Valor.Inteiro -> v.v != 0L
        is Valor.Decimal -> v.v != 0.0
        else -> false
    }

    private fun valoresIguais(a: Valor, b: Valor): Boolean = when {
        a is Valor.Inteiro && b is Valor.Inteiro -> a.v == b.v
        a is Valor.Texto && b is Valor.Texto -> a.v == b.v
        a is Valor.Caractere && b is Valor.Caractere -> a.v == b.v
        else -> paraDouble(a) == paraDouble(b)
    }

    // -------------------------------------------------------------
    // Chamada de função (própria do usuário ou biblioteca padrão)
    // -------------------------------------------------------------

    private suspend fun chamarFuncao(chamada: ChamadaFuncao, ambienteChamador: Ambiente): Valor {
        val bibliotecaResultado = tentarChamarBiblioteca(chamada, ambienteChamador)
        if (bibliotecaResultado != null) return bibliotecaResultado

        val funcao = funcoes[chamada.nome]
        ?: throw ErroExecucao("função '${chamada.nome}' não encontrada", chamada.linha)

        // Declaração externa (corpo == null): função de lib real em C, sem implementação
        // em PortugolTipado — o Preview (interpretador Kotlin puro) não tem como executá-la de verdade,
        // já que não tem acesso à lib nativa. Erro claro em vez de rodar corpo vazio.
        val corpoFuncao = funcao.corpo
        ?: throw ErroExecucao(
            "a função '${chamada.nome}' é uma declaração externa (de lib incluída via 'inclua') " +
            "e não pode ser simulada no Preview — funciona só no C gerado de verdade",
            chamada.linha
        )

        val ambienteFuncao = novoAmbiente()
        // Guarda pares (nome do parâmetro, expressão de origem) para os casos
        // 'altere' em que a origem é campo/índice (não uma caixa compartilhável
        // diretamente) — escreve de volta manualmente ao final da chamada.
        val referenciasParaEscreverDeVolta = mutableListOf<Pair<String, No>>()

        for (i in funcao.parametros.indices) {
            val param = funcao.parametros[i]
            val argExpr = chamada.argumentos.getOrNull(i) ?: continue

            if (param.ehAlterar) {
                when (argExpr) {
                    is Identificador -> {
                        // Passagem por referência real: compartilha a MESMA caixa da variável original
                        val caixaOriginal = ambienteChamador.caixaDe(argExpr.nome)
                        if (caixaOriginal != null) {
                            ambienteFuncao.declararComCaixa(param.nome, caixaOriginal)
                        } else {
                            ambienteFuncao.declarar(param.nome, avaliar(argExpr, ambienteChamador))
                        }
                    }
                    is AcessoCampo, is AcessoIndice -> {
                        // Campo/índice não tem "caixa" própria: copia o valor atual,
                        // deixa a função mexer na cópia, e escreve de volta ao final.
                        ambienteFuncao.declarar(param.nome, avaliar(argExpr, ambienteChamador))
                        referenciasParaEscreverDeVolta.add(param.nome to argExpr)
                    }
                    else -> {
                        ambienteFuncao.declarar(param.nome, avaliar(argExpr, ambienteChamador))
                    }
                }
            } else {
                ambienteFuncao.declarar(param.nome, ajustarAoTipo(copiar(avaliar(argExpr, ambienteChamador)), param.tipo))
            }
        }

        val resultado = try {
            for (comando in corpoFuncao) {
                executarComando(comando, ambienteFuncao)
            }
            if (chamada.tentada) ultimoErro = null
            Valor.Vazio
        } catch (sinal: SinalRetorno) {
            if (chamada.tentada) ultimoErro = null
            ajustarAoTipo(sinal.valor, funcao.tipoRetorno)
        } catch (falha: SinalFalha) {
            ultimoErro = falha.mensagem
            valorPadrao(funcao.tipoRetorno)
        }

        // Propaga de volta o valor final dos parâmetros 'altere' que vieram
        // de campo/índice (struct.campo, array[i]).
        for ((nomeParam, origem) in referenciasParaEscreverDeVolta) {
            val valorFinal = ambienteFuncao.obter(nomeParam)
            atribuirValorEm(origem, valorFinal, ambienteChamador)
        }

        return resultado
    }

    /** Funções das bibliotecas padrão (math, string, stdlib...) simuladas em Kotlin.
    *  Retorna null se o nome não é uma função de biblioteca conhecida.
    *  Nomes em imperativo, sincronizados com Transpilador.funcoesTraduzidas. */
    /** A mesma limitação de escrita que o C aplica aos textos locais (255 bytes). */
    private fun limitarTexto(texto: String): String {
        val destino = StringBuilder()
        var bytes = 0
        for (caractere in texto) {
            val tamanho = caractere.toString().toByteArray(Charsets.UTF_8).size
            if (bytes + tamanho >= 256) break
            destino.append(caractere)
            bytes += tamanho
        }
        return destino.toString()
    }

    private suspend fun tentarChamarBiblioteca(chamada: ChamadaFuncao, ambiente: Ambiente): Valor? {
        suspend fun arg(i: Int): Valor = avaliar(chamada.argumentos[i], ambiente)
        suspend fun argD(i: Int): Double = paraDouble(arg(i))

        if (LibInterface.ehFuncao(chamada.nome) && chamada.nome !in funcoes) {
            return chamarFuncaoInterface(chamada, ambiente)
        }

        if (LibGraficos.ehFuncao(chamada.nome)) {
            return chamarFuncaoGrafica(chamada, ambiente)
        }

        return when (chamada.nome) {
            "@falhe" -> throw SinalFalha(formatarValor(arg(0)))
            "@falhou" -> Valor.Logico(ultimoErro != null)
            "@erro" -> Valor.Texto(ultimoErro ?: "")
            "@reprovado" -> throw ErroExecucao("teste ${formatarValor(arg(0))}: falhou na linha ${chamada.linha}", chamada.linha)
            "@crescer" -> {
                val itens = (arg(0) as Valor.Array).itens
                itens.add(valorPadrao(elementosDeLista[itens] ?: Tipo(TipoDado.INTEIRO)))
                Valor.Vazio
            }
            "@ultimo" -> Valor.Inteiro((arg(0) as Valor.Array).itens.size - 1L)
            "@fatia" -> {
                val itens = (arg(0) as Valor.Array).itens
                val de = inteiroDe(arg(1))
                val ate = inteiroDe(arg(2))
                if (de < 0 || ate < de || ate > itens.size)
                    throw ErroExecucao("a fatia $de..$ate não cabe no array (tamanho ${itens.size})", chamada.linha)
                Valor.Array(itens.subList(de.toInt(), ate.toInt()))
            }
            "copie", "junte" -> {
                val destino = chamada.argumentos.firstOrNull()
                    ?: throw ErroExecucao("Falta indicar o texto a alterar.", chamada.linha)
                val origem = (arg(1) as? Valor.Texto)?.v
                    ?: throw ErroExecucao("O segundo argumento tem de ser texto.", chamada.linha)
                val anterior = if (chamada.nome == "junte")
                    (avaliar(destino, ambiente) as? Valor.Texto)?.v ?: "" else ""
                val resultado = Valor.Texto(limitarTexto(anterior + origem))
                atribuirValorEm(destino, resultado, ambiente)
                resultado
            }
            "raiz" -> Valor.Decimal(sqrt(argD(0)))
            "raiz_cubica" -> Valor.Decimal(argD(0).pow(1.0 / 3.0))
            "potencia" -> Valor.Decimal(argD(0).pow(argD(1)))
            "absoluto" -> Valor.Decimal(abs(argD(0)))
            "absoluto_int" -> Valor.Inteiro(abs((arg(0) as? Valor.Inteiro)?.v ?: 0))
            "piso" -> Valor.Decimal(floor(argD(0)))
            "teto" -> Valor.Decimal(ceil(argD(0)))
            "arredondar" -> Valor.Decimal(round(argD(0)))
            "truncar" -> Valor.Decimal(truncate(argD(0)))
            "seno" -> Valor.Decimal(sin(argD(0)))
            "cosseno" -> Valor.Decimal(cos(argD(0)))
            "tangente" -> Valor.Decimal(tan(argD(0)))
            "exponencial" -> Valor.Decimal(exp(argD(0)))
            "logaritmo" -> Valor.Decimal(ln(argD(0)))
            "logaritmo10" -> Valor.Decimal(log10(argD(0)))
            "hipotenusa" -> Valor.Decimal(hypot(argD(0), argD(1)))
            "resto" -> Valor.Decimal(argD(0).rem(argD(1)))

            "libere" -> Valor.Vazio
            "tamanho_do_ficheiro" -> if (chamada.nome in funcoes) null else {
                val f = java.io.File(formatarValor(arg(0)))
                Valor.Inteiro(if (f.isFile && f.length() <= Int.MAX_VALUE) f.length() else -1L)
            }
            "leia_ficheiro" -> if (chamada.nome in funcoes) null else {
                val f = java.io.File(formatarValor(arg(0)))
                val dados = arg(1) as Valor.Array
                val lidos = runCatching { f.inputStream().use { val b = ByteArray(dados.itens.size)
                    var n = 0
                    while (n < b.size) { val r = it.read(b, n, b.size - n); if (r < 0) break; n += r }
                    b.copyOf(n) } }.getOrNull()
                lidos?.forEachIndexed { i, b -> dados.itens[i] = Valor.Inteiro((b.toInt() and 0xFF).toLong()) }
                Valor.Inteiro(lidos?.size?.toLong() ?: -1L)
            }
            "grave_ficheiro" -> if (chamada.nome in funcoes) null else {
                val f = java.io.File(formatarValor(arg(0)))
                val dados = arg(1) as Valor.Array
                val n = inteiroDe(arg(2)).toInt()
                if (n < 0 || n > dados.itens.size) throw ErroExecucao("não há $n octetos para gravar", chamada.linha)
                val temporario = java.io.File(f.path + ".tc_tmp")
                Valor.Logico(runCatching {
                    temporario.writeBytes(ByteArray(n) { inteiroDe(dados.itens[it]).toByte() })
                    if (!temporario.renameTo(f)) { temporario.delete(); error("renomear") }
                }.isSuccess)
            }
            "interprete_inteiro", "interprete_decimal" -> if (chamada.nome in funcoes) null else {
                val t = ((arg(0) as? Valor.Texto)?.v ?: "").trim()
                if (chamada.nome == "interprete_inteiro") {
                    val n = t.toIntOrNull()
                    ultimoErro = if (n != null) null
                        else if (t.matches(Regex("[+-]?\\d+"))) "o número não cabe num inteiro"
                        else "o texto não é um número inteiro"
                    Valor.Inteiro((n ?: 0).toLong())
                } else {
                    val n = t.toDoubleOrNull()?.takeIf { t.none { c -> c in "xXnNdDfF" } && it.isFinite() }
                    ultimoErro = if (n != null) null else "o texto não é um número"
                    Valor.Decimal(n ?: 0.0)
                }
            }
            "conte_caracteres" -> if (chamada.nome in funcoes) null else {
                val t = (arg(0) as? Valor.Texto)?.v ?: ""
                Valor.Inteiro(t.codePointCount(0, t.length).toLong())
            }
            "utf8_valido" -> if (chamada.nome in funcoes) null else
                Valor.Logico(((arg(0) as? Valor.Texto)?.v ?: "").none { it == '\uFFFD' })
            "corte" -> if (chamada.nome in funcoes) null else Valor.Inteiro(inteiroDe(arg(0)) and 0xFF)
            "octeto_de" -> if (chamada.nome in funcoes) null else Valor.Inteiro(inteiroDe(arg(0)).also {
                if (it !in 0..255) throw ErroExecucao("o valor não cabe num octeto", chamada.linha)
            })
            "some_em_volta", "subtraia_em_volta", "multiplique_em_volta" -> if (chamada.nome in funcoes) null else {
                val a = inteiroDe(arg(0))
                val b = inteiroDe(arg(1))
                val r = when (chamada.nome) { "some_em_volta" -> a + b; "subtraia_em_volta" -> a - b; else -> a * b }
                Valor.Inteiro(r and 0xFFFFFFFFL)
            }
            "tamanho_de" -> if (chamada.nome in funcoes) null else
                Valor.Inteiro(((arg(0) as? Valor.Array)?.itens?.size ?: 0).toLong())
            "tamanho" -> Valor.Inteiro(((arg(0) as? Valor.Texto)?.v?.length ?: 0).toLong())
            "compare" -> {
                val a = (arg(0) as? Valor.Texto)?.v ?: ""
                val b = (arg(1) as? Valor.Texto)?.v ?: ""
                Valor.Inteiro(a.compareTo(b).toLong())
            }
            "maiusculo" -> Valor.Caractere(((arg(0) as? Valor.Caractere)?.v ?: ' ').uppercaseChar())
            "minusculo" -> Valor.Caractere(((arg(0) as? Valor.Caractere)?.v ?: ' ').lowercaseChar())
            "eh_letra" -> Valor.Logico(((arg(0) as? Valor.Caractere)?.v ?: ' ').isLetter())
            "eh_numero" -> Valor.Logico(((arg(0) as? Valor.Caractere)?.v ?: ' ').isDigit())

            "converta_inteiro" -> Valor.Inteiro(((arg(0) as? Valor.Texto)?.v?.trim()?.toLongOrNull()) ?: 0)
            "converta_decimal" -> Valor.Decimal(((arg(0) as? Valor.Texto)?.v?.trim()?.toDoubleOrNull()) ?: 0.0)
            "aleatorio" -> Valor.Inteiro((0..32767).random().toLong()) // simula RAND_MAX comum do C

            else -> null
        }
    }

    // -------------------------------------------------------------
    // Biblioteca gráfica (LibGraficos): delega para a implementação de Graficos
    // recebida no construtor. Se nenhum host implementou (graficos == null),
    // erro claro em vez de crash silencioso.
    // -------------------------------------------------------------

    private suspend fun chamarFuncaoGrafica(chamada: ChamadaFuncao, ambiente: Ambiente): Valor {
        val g = graficos
            ?: throw ErroExecucao(
                "o programa usa a biblioteca gráfica ('inclua graficos'), mas esta plataforma não tem suporte gráfico",
                chamada.linha
            )
        val args = chamada.argumentos.map { valorParaAny(avaliar(it, ambiente)) }
        // renderize e aguarde devolvem o controlo a interface (o programa nao trava
        // o app), entao um laco de jogo que os chama a cada volta nao e "infinito".
        if (chamada.nome == "renderize" || chamada.nome == "aguarde") {
            passos = 0
        }
        val resultado = try {
            LibGraficos.chamar(chamada.nome, g, args)
        } catch (e: ErroGrafico) {
            throw ErroExecucao(e.message ?: "erro na biblioteca gráfica", chamada.linha)
        }
        if (chamada.nome == "abra_janela") janelaAberta = true
        if (chamada.nome == "renderize") {
            // fim do quadro: remove componentes nao chamados e avanca a fila de cliques
            interfaceUi?.fimQuadro(componentesNoQuadro)
            componentesNoQuadro = 0
            idsDoQuadro.clear()
        }
        return anyParaValor(resultado)
    }

    /** Valor (interno do interpretador) -> tipo simples do Kotlin que LibGraficos espera. */
    private fun valorParaAny(v: Valor): Any = when (v) {
        is Valor.Inteiro -> v.v
        is Valor.Decimal -> v.v
        is Valor.Texto -> v.v
        is Valor.Caractere -> v.v.toString()
        is Valor.Logico -> v.v
        else -> throw ErroExecucao("tipo de valor não suportado como argumento de função gráfica", 0)
    }

    /** Resultado de LibGraficos.chamar (Any? simples) -> Valor interno do interpretador. */
    private fun anyParaValor(resultado: Any?): Valor = when (resultado) {
        null -> Valor.Vazio
        is Long -> Valor.Inteiro(resultado)
        is Int -> Valor.Inteiro(resultado.toLong())
        is Double -> Valor.Decimal(resultado)
        is String -> Valor.Texto(resultado)
        is Boolean -> Valor.Logico(resultado)
        else -> Valor.Vazio
    }

    // -------------------------------------------------------------
    // Formatação de valor para saída (equivalente ao printf com %d/%f/%s/%c)
    // -------------------------------------------------------------

    /** Converte o texto digitado pelo usuário (via leia()) para o Valor do tipo
    *  declarado da variável, imitando o comportamento de scanf com %d/%f/%s/%c. */
    private fun converterTextoParaTipo(texto: String, atual: Valor): Valor {
        val limpo = texto.trim()
        return when (atual) {
            is Valor.Decimal -> Valor.Decimal(limpo.toDoubleOrNull() ?: 0.0)
            is Valor.Caractere -> Valor.Caractere(limpo.firstOrNull() ?: ' ')
            is Valor.Texto -> Valor.Texto(texto.removeSuffix("\n").removeSuffix("\r"))
            else -> Valor.Inteiro(limpo.toLongOrNull() ?: 0)
        }
    }

    private fun formatarValor(v: Valor): String = when (v) {
        is Valor.Inteiro -> v.v.toString()
        is Valor.Decimal -> String.format("%.6f", v.v)
        is Valor.Texto -> v.v
        is Valor.Caractere -> v.v.toString()
        is Valor.Logico -> if (v.v) "1" else "0"
        is Valor.Array -> "[array]"
        is Valor.Struct -> "[struct ${v.nomeTipo}]"
        is Valor.Vazio -> ""
    }

    /** Converte escapes literais (\n, \t, \\, \") do código-fonte em caracteres reais,
    *  igual o compilador C faria ao processar uma string literal. */
    private fun resolverEscapes(texto: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < texto.length) {
            val c = texto[i]
            if (c == '\\' && i + 1 < texto.length) {
                when (texto[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '"' -> { sb.append('"'); i += 2 }
                    '\'' -> { sb.append('\''); i += 2 }
                    '0' -> { i += 2 } // caractere nulo, ignorado na exibição
                    'u' -> {
                        // \uXXXX -> caractere Unicode de 4 dígitos hex (usado para \u001B = ESC)
                        val fim = i + 6
                        if (fim <= texto.length) {
                            val hex = texto.substring(i + 2, fim)
                            val codigo = hex.toIntOrNull(16)
                            if (codigo != null) {
                                sb.append(codigo.toChar())
                                i = fim
                            } else {
                                sb.append(c); i += 1
                            }
                        } else {
                            sb.append(c); i += 1
                        }
                    }
                    'x' -> {
                        // \xHH -> caractere hexadecimal (1-2 dígitos), equivalente C
                        var j = i + 2
                        val inicioHex = j
                        while (j < texto.length && j < inicioHex + 2 && texto[j].isDigit_hex()) j++
                        val hex = texto.substring(inicioHex, j)
                        val codigo = hex.toIntOrNull(16)
                        if (codigo != null && hex.isNotEmpty()) {
                            sb.append(codigo.toChar())
                            i = j
                        } else {
                            sb.append(c); i += 1
                        }
                    }
                    in '0'..'7' -> {
                        // \NNN -> caractere octal (até 3 dígitos), ex: \033 = ESC
                        var j = i + 1
                        val inicioOital = j
                        while (j < texto.length && j < inicioOital + 3 && texto[j] in '0'..'7') j++
                        val octal = texto.substring(inicioOital, j)
                        val codigo = octal.toIntOrNull(8)
                        if (codigo != null) {
                            sb.append(codigo.toChar())
                            i = j
                        } else {
                            sb.append(c); i += 1
                        }
                    }
                    else -> { sb.append(c); i += 1 }
                }
            } else {
                sb.append(c); i += 1
            }
        }
        return sb.toString()
    }


    // -------------------------------------------------------------
    // Biblioteca 'interface' (componente, clique, leia com id...)
    // -------------------------------------------------------------

    private fun interfaceDoHost(linha: Int, nome: String): Interface {
        val ui = interfaceUi ?: throw ErroExecucao(
            "o programa usa a biblioteca 'interface', mas esta plataforma não tem suporte (precisa de WebView)",
            linha
        )
        if (!janelaAberta) throw ErroExecucao("$nome chamado antes de abra_janela", linha)
        return ui
    }

    private suspend fun executarComponente(c: Componente, ambiente: Ambiente) {
        val ui = interfaceDoHost(c.linha, "componente")

        suspend fun inteiro(n: No): Int =
            ((avaliar(n, ambiente) as? Valor.Inteiro)?.v
                ?: throw ErroExecucao("componente: os argumentos devem ser inteiros", c.linha)).toInt()

        val x = inteiro(c.x)
        val y = inteiro(c.y)
        val largura = inteiro(c.largura)
        val altura = inteiro(c.altura)
        if (largura <= 0) throw ErroExecucao("componente: a largura deve ser maior que zero", c.linha)
        if (altura <= 0) throw ErroExecucao("componente: a altura deve ser maior que zero", c.linha)

        val sb = StringBuilder()
        preencherCorpo(c.partes, ambiente, sb)
        val html = sb.toString()

        for (m in REGEX_ID.findAll(html)) {
            val id = m.groupValues[2]
            if (!idsDoQuadro.add(id)) throw ErroExecucao("componente: o id '$id' está repetido", c.linha)
        }

        ui.componente(componentesNoQuadro, x, y, largura, altura, html)
        componentesNoQuadro++
    }

    private val REGEX_ID = Regex("""(?<![\w-])id\s*=\s*(["'])(.*?)\1""")

    private fun escaparHtml(t: String): String = t
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")

    private suspend fun preencherCorpo(partes: List<ParteCorpo>, ambiente: Ambiente, sb: StringBuilder) {
        for (p in partes) {
            when (p) {
                is ParteTexto -> sb.append(p.texto)
                is ParteValor -> sb.append(escaparHtml(formatarValor(avaliar(p.expressao, ambiente))))
                is ParteSe -> {
                    if (verdadeiro(avaliar(p.condicao, ambiente))) {
                        preencherCorpo(p.entao, ambiente, sb)
                    } else {
                        p.senao?.let { preencherCorpo(it, ambiente, sb) }
                    }
                }
                is ParteCiclo -> preencherCiclo(p, ambiente, sb)
            }
        }
    }

    private suspend fun preencherCiclo(p: ParteCiclo, ambiente: Ambiente, sb: StringBuilder) {
        when (val cab = p.cabecalho) {
            is ComandoPara -> {
                ambiente.entrarEscopo()
                try {
                    cab.inicializacao?.let { executarComando(it, ambiente) }
                    while (cab.condicao == null || verdadeiro(avaliar(cab.condicao, ambiente))) {
                        contarPasso(p.linha)
                        preencherCorpo(p.corpo, ambiente, sb)
                        cab.incremento?.let { executarComando(it, ambiente) }
                    }
                } finally {
                    ambiente.sairEscopo()
                }
            }
            is ComandoParaCada -> {
                val itens = (avaliar(cab.array, ambiente) as? Valor.Array)?.itens ?: mutableListOf()
                for (item in itens) {
                    contarPasso(p.linha)
                    ambiente.entrarEscopo()
                    ambiente.declarar(cab.nomeElemento, item)
                    try {
                        preencherCorpo(p.corpo, ambiente, sb)
                    } finally {
                        ambiente.sairEscopo()
                    }
                }
            }
            is ComandoEnquanto -> {
                while (verdadeiro(avaliar(cab.condicao, ambiente))) {
                    contarPasso(p.linha)
                    preencherCorpo(p.corpo, ambiente, sb)
                }
            }
            else -> {}
        }
    }

    private suspend fun chamarFuncaoInterface(chamada: ChamadaFuncao, ambiente: Ambiente): Valor {
        val ui = interfaceDoHost(chamada.linha, chamada.nome)
        val args = chamada.argumentos.map { valorParaAny(avaliar(it, ambiente)) }
        val resultado = try {
            LibInterface.chamar(chamada.nome, ui, args)
        } catch (e: ErroInterface) {
            throw ErroExecucao(e.message ?: "erro na biblioteca interface", chamada.linha)
        }
        return anyParaValor(resultado)
    }

    /** Texto do campo, ou null se ainda nao existe (primeiro quadro). */
    private suspend fun textoDoCampo(l: LeiaCampo, ambiente: Ambiente): String? {
        val ui = interfaceDoHost(l.linha, "leia")
        val id = (avaliar(l.idCampo, ambiente) as? Valor.Texto)?.v ?: ""
        if (id.isBlank()) throw ErroExecucao("leia: o id não pode ser vazio", l.linha)
        return ui.leiaCampo(id)
    }

    /** leia(variavel, "id"): expressao logica; so atribui se o texto for valido para o tipo. */
    private suspend fun avaliarLeiaCampo(l: LeiaCampo, ambiente: Ambiente): Valor {
        val alvo = l.alvo ?: throw ErroExecucao(
            "leia(\"id\") só pode ser usado na declaração: inteiro x = leia(\"id\")", l.linha
        )
        val texto = textoDoCampo(l, ambiente) ?: return Valor.Logico(false)
        val base = when (avaliar(alvo, ambiente)) {
            is Valor.Inteiro -> TipoDado.INTEIRO
            is Valor.Decimal -> TipoDado.DUPLO
            is Valor.Texto -> TipoDado.TEXTO
            is Valor.Caractere -> TipoDado.CARACTERE
            is Valor.Logico -> TipoDado.LOGICO
            else -> return Valor.Logico(false)
        }
        val novo = converterCampo(texto, base) ?: return Valor.Logico(false)
        atribuirValorEm(alvo, novo, ambiente)
        return Valor.Logico(true)
    }

    /** inteiro x = leia("id"): nao valida; invalido ou ausente deixa o valor vazio do tipo. */
    private suspend fun lerCampoNaDeclaracao(l: LeiaCampo, tipo: Tipo, ambiente: Ambiente): Valor {
        val texto = textoDoCampo(l, ambiente) ?: return valorPadrao(tipo)
        return converterCampo(texto, tipo.base) ?: valorPadrao(tipo)
    }

    private fun converterCampo(texto: String, base: TipoDado?): Valor? {
        val limpo = texto.trim()
        return when (base) {
            TipoDado.INTEIRO, TipoDado.INTEIRO_LONGO, TipoDado.INTEIRO_CURTO,
            TipoDado.INTEIRO_POSITIVO, TipoDado.INTEIRO_GIGANTE, TipoDado.OCTETO -> limpo.toLongOrNull()?.let { Valor.Inteiro(it) }
            TipoDado.REAL, TipoDado.DUPLO, TipoDado.DUPLO_LONGO ->
                limpo.replace(',', '.').toDoubleOrNull()?.let { Valor.Decimal(it) }
            TipoDado.CARACTERE -> if (limpo.length == 1) Valor.Caractere(limpo[0]) else null
            TipoDado.TEXTO -> if (limpo.isNotEmpty() && limpo.length <= 256) Valor.Texto(limpo) else null
            TipoDado.LOGICO -> when (limpo.lowercase()) {
                "1", "true", "verdadeiro", "on" -> Valor.Logico(true)
                "0", "false", "falso", "" -> Valor.Logico(false)
                else -> null
            }
            else -> null
        }
    }

    private fun Char.isDigit_hex(): Boolean = this.isDigit() || this in 'a'..'f' || this in 'A'..'F'
}
