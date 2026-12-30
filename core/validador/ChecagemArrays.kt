package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/** Arrays passados a funções: o tipo tem de bater certo, porque o tamanho segue junto no C. */
class ChecagemArrays(private val fonte: String) {

    private var funcoes = mapOf<String, DeclaracaoFuncao>()
    private var estruturas = mapOf<String, DeclaracaoStruct>()
    private var variaveis = mutableMapOf<String, Tipo>()
    private var constantes = mutableSetOf<String>()
    private var retorno: Tipo? = null
    private var alocados = mutableSetOf<String>() // arrays criados com 'aloque'
    private var listas = mutableSetOf<String>() // 'lista' criada aqui ou recebida com 'altere'
    private val pedidos = setOf("aloque", "aloque_zerado", "realoque", "@lista")

    fun validar(programa: Programa, modulos: List<Programa>) {
        val globais = modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais
        funcoes = globais.filterIsInstance<DeclaracaoFuncao>().associateBy { it.nome }
        estruturas = globais.filterIsInstance<DeclaracaoStruct>().associateBy { it.nome }

        for (funcao in programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>()) {
            validarAssinatura(funcao)
            variaveis = externas(modulos + programa)
            constantes = tabelas(modulos + programa)
            alocados = mutableSetOf()
            listas = funcao.parametros.filter { it.ehLista }.map { it.nome }.toMutableSet()
            retorno = funcao.tipoRetorno
            funcao.parametros.forEach {
                variaveis[it.nome] = it.tipo
                if (it.ehConstante) constantes.add(it.nome)
            }
            funcao.corpo?.let { bloco(it) }
        }
        programa.inicio?.let {
            variaveis = externas(modulos + programa)
            constantes = tabelas(modulos + programa)
            alocados = mutableSetOf()
            listas = mutableSetOf()
            retorno = null
            bloco(it.comandos)
        }
    }

    private fun externas(programas: List<Programa>) = programas.flatMap { it.declaracoesGlobais }
        .filterIsInstance<DeclaracaoVariavel>().associate { it.nome to it.tipo }.toMutableMap()

    private fun tabelas(programas: List<Programa>) = programas.flatMap { it.declaracoesGlobais }
        .filterIsInstance<DeclaracaoVariavel>().filter { it.valorInicial != null }.map { it.nome }.toMutableSet()

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun validarAssinatura(funcao: DeclaracaoFuncao) {
        if (funcao.tipoRetorno.ehArray) erro(funcao.linha, "uma função não pode devolver um array: passa-o como parâmetro")
        for (p in funcao.parametros) {
            if (!p.tipo.ehArray) continue
            if (p.tipo.ehArray2D) erro(p.linha, "ainda não é possível passar matrizes a funções")
            if (p.ehAlterar && !p.ehLista) erro(p.linha, "um array já pode ser alterado pela função: tira o 'altere'")
            if (funcao.parametros.any { it.nome == "${p.nome}_tamanho" })
                erro(p.linha, "o nome '${p.nome}_tamanho' está reservado para o tamanho de '${p.nome}'")
        }
    }

    private fun tipoDe(no: No): Tipo? = when (no) {
        is Identificador -> variaveis[no.nome]
        is AcessoCampo -> tipoDe(no.objeto)?.nomeStruct?.let { estruturas[it] }?.campos?.find { it.nome == no.campo }?.tipo
        is AcessoIndice -> tipoDe(no.array)?.let {
            if (it.ehArray2D) it.copy(ehArray2D = false) else it.copy(ehArray = false, tamanhoFixo = null)
        }
        is ChamadaFuncao -> if (no.nome != "@fatia") null else tipoDe(no.argumentos[0])?.copy(tamanhoFixo = null)
        else -> null
    }

    private val operadoresBits = setOf("&", "|", "^", "<<", ">>")

    private enum class Classe { LITERAL, SINAL, POSITIVO, OCTETO }

    private fun classeDo(t: Tipo?): Classe? = if (t == null || t.ehArray || t.ehArray2D || t.nomeStruct != null) null
        else when (t.base) {
            TipoDado.INTEIRO -> Classe.SINAL
            TipoDado.INTEIRO_POSITIVO -> Classe.POSITIVO
            TipoDado.OCTETO -> Classe.OCTETO
            else -> null
        }

    private fun numero(no: No): Long? = when {
        no is Numero && no.tipo == TipoDado.INTEIRO -> no.valor.toLongOrNull()
        no is OperacaoUnaria && no.operador == "-" -> numero(no.operando)?.let { -it }
        else -> null
    }

    private fun classe(no: No): Classe? = when (no) {
        is Numero -> if (no.tipo != TipoDado.INTEIRO) null
            else if (no.escrita != null && no.valor.toLong() > Int.MAX_VALUE) Classe.POSITIVO else Classe.LITERAL
        is Identificador, is AcessoCampo, is AcessoIndice -> classeDo(tipoDe(no))
        is ChamadaFuncao -> funcoes[no.nome]?.let { classeDo(it.tipoRetorno) } ?: when (no.nome) {
            "@ultimo", "tamanho_de", "tamanho_do_ficheiro", "leia_ficheiro" -> Classe.SINAL
            "octeto_de", "corte" -> Classe.OCTETO
            "some_em_volta", "subtraia_em_volta", "multiplique_em_volta" -> Classe.POSITIVO
            else -> null
        }
        is OperacaoUnaria -> if (no.operador == "!") null else classe(no.operando)
        is OperacaoBinaria -> {
            val a = classe(no.esquerda)
            val b = classe(no.direita)
            if (a == null || b == null) null else when (no.operador) {
                "<<" -> if (a == Classe.OCTETO) Classe.POSITIVO else a
                ">>" -> a
                "&", "|", "^" -> when {
                    a == Classe.POSITIVO || b == Classe.POSITIVO -> Classe.POSITIVO
                    a == Classe.SINAL || b == Classe.SINAL -> Classe.SINAL
                    a == b -> a
                    // octeto com um número fixo
                    else -> if ((numero(if (a == Classe.LITERAL) no.esquerda else no.direita) ?: -1) in 0..255)
                        Classe.OCTETO else Classe.SINAL
                }
                "+", "-", "*", "/", "%" -> when {
                    a == Classe.POSITIVO || b == Classe.POSITIVO -> Classe.POSITIVO
                    a == Classe.LITERAL && b == Classe.LITERAL -> Classe.LITERAL
                    else -> Classe.SINAL
                }
                else -> null
            }
        }
        else -> null
    }

    private fun ehInteiro(no: No): Boolean = classe(no) != null

    /** Nada se corta às escondidas: um 'octeto' só recebe outro octeto ou um número de 0 a 255. */
    private fun destino(tipo: Tipo?, valor: No, linha: Int) {
        if (tipo == null) return
        val nome = tipo.nomeStruct
        if (valor is ArrayLiteral) {
            val campos = nome?.let { estruturas[it] }?.campos
            when {
                tipo.ehArray2D -> valor.valores.forEach { destino(tipo.copy(ehArray2D = false, ehArray = true), it, linha) }
                tipo.ehArray -> valor.valores.forEach { destino(tipo.copy(ehArray = false), it, linha) }
                campos != null -> campos.zip(valor.valores).forEach { destino(it.first.tipo, it.second, linha) }
            }
            return
        }
        if (tipo.base == TipoDado.INTEIRO && nome == null && !tipo.ehArray && !tipo.ehArray2D &&
            (valor as? Numero)?.escrita != null && valor.valor.toLong() > Int.MAX_VALUE)
            erro(linha, "'${valor.escrita}' não cabe num 'inteiro': usa 'inteiro positivo'")
        if (tipo.base != TipoDado.OCTETO || nome != null || tipo.ehArray || tipo.ehArray2D) return
        if (classe(valor) == Classe.OCTETO || (numero(valor) ?: -1) in 0..255) return
        erro(linha, "isto pode não caber num 'octeto': usa octeto_de(x), que verifica, ou corte(x), que corta")
    }

    private fun exigirInteiro(no: No, operador: String, linha: Int) {
        if (!ehInteiro(no)) erro(linha, "'$operador' só aceita valores 'inteiro', 'inteiro positivo' ou 'octeto'")
    }

    private fun bloco(comandos: List<No>) {
        val antes = variaveis.toMutableMap()
        val listasAntes = listas.toMutableSet()
        val constantesAntes = constantes.toMutableSet()
        val alocadosAntes = alocados.toMutableSet()
        comandos.forEach { ver(it) }
        variaveis = antes
        listas = listasAntes
        constantes = constantesAntes
        alocados = alocadosAntes
    }

    private fun pedido(no: No?) = (no as? ChamadaFuncao)?.takeIf { it.nome in pedidos && it.nome !in funcoes }

    private fun reservar(no: DeclaracaoVariavel, chamada: ChamadaFuncao) {
        val t = no.tipo
        val elementos = setOf(TipoDado.TEXTO, TipoDado.VAZIO, TipoDado.TEMPO)
        val lista = chamada.nome == "@lista"
        if (!lista && (chamada.nome != "aloque" || chamada.argumentos.size != 1))
            erro(no.linha, "um array pede-se com 'aloque(quantos)', que já começa a zeros")
        if (t.ehArray2D || t.tamanhoFixo != null || (!lista && t.nomeStruct != null) || (t.nomeStruct == null && t.base in elementos) || no.ehConstante)
            erro(no.linha, if (lista) "uma lista só guarda números, caracteres, lógicos ou estruturas" else "'aloque' só cria arrays simples de números, caracteres ou lógicos (ex: inteiro v[] = aloque(n))")
        if (lista) return
        ver(chamada.argumentos[0])
        if (!ehInteiro(chamada.argumentos[0])) erro(no.linha, "o tamanho em 'aloque' tem de ser 'inteiro'")
        if ("${no.nome}_tamanho" in variaveis) erro(no.linha, "o nome '${no.nome}_tamanho' está reservado")
    }

    private fun declarar(no: DeclaracaoVariavel) {
        if (no.nome.removeSuffix("_tamanho") != no.nome && no.nome.removeSuffix("_tamanho") in alocados)
            erro(no.linha, "o nome '${no.nome}' está reservado")
        val chamadaPedido = pedido(no.valorInicial)
        val alocado = no.tipo.ehArray && chamadaPedido != null
        if (alocado) reservar(no, chamadaPedido!!) else {
            ver(no.valorInicial)
            no.valorInicial?.let { destino(no.tipo, it, no.linha) }
        }
        if (alocado) alocados.add(no.nome) else alocados.remove(no.nome)
        if (chamadaPedido?.nome == "@lista") listas.add(no.nome) else listas.remove(no.nome)
        if (no.ehConservada && no.tipo.nomeStruct != null)
            erro(no.linha, "'conserve' não aceita estruturas nem tipos externos")
        variaveis[no.nome] = no.tipo
        if (no.ehConstante) constantes.add(no.nome) else constantes.remove(no.nome)
    }

    private fun raiz(no: No): String? = when (no) {
        is Identificador -> no.nome
        is AcessoIndice -> raiz(no.array)
        is ChamadaFuncao -> if (no.nome == "@fatia") raiz(no.argumentos[0]) else null
        is AcessoCampo -> raiz(no.objeto)
        else -> null
    }

    // um campo ou elemento 'texto' não tem memória própria: escrever lá dentro rebenta no C
    private fun semEscritaDirecta(destino: No, linha: Int) {
        if (destino is Identificador) return
        val tipo = tipoDe(destino) ?: return
        if (tipo.base == TipoDado.TEXTO && tipo.nomeStruct == null && !tipo.ehArray)
            erro(linha, "lê primeiro para uma variável 'texto' e atribui-a depois ao campo")
    }

    private fun ficheiro(no: ChamadaFuncao) {
        if (no.nome in setOf("interprete_inteiro", "interprete_decimal", "conte_caracteres", "utf8_valido")) {
            val texto = no.argumentos.singleOrNull() ?: erro(no.linha, "'${no.nome}' recebe 1 argumento")
            if (texto !is Texto && tipoDe(texto)?.let { it.base == TipoDado.TEXTO && it.nomeStruct == null && !it.ehArray } != true)
                erro(no.linha, "'${no.nome}' recebe um 'texto'")
            return
        }
        val quantos = mapOf("tamanho_do_ficheiro" to 1, "leia_ficheiro" to 2, "grave_ficheiro" to 3)[no.nome] ?: return
        if (no.argumentos.size != quantos) erro(no.linha, "'${no.nome}' recebe $quantos argumento(s)")
        val caminho = no.argumentos[0]
        if (caminho !is Texto && tipoDe(caminho)?.let { it.base == TipoDado.TEXTO && it.nomeStruct == null && !it.ehArray } != true)
            erro(no.linha, "o primeiro argumento de '${no.nome}' é o nome do ficheiro ('texto')")
        if (quantos == 1) return
        val dados = tipoDe(no.argumentos[1])
        if (dados == null || !dados.ehArray || dados.ehArray2D || dados.base != TipoDado.OCTETO || dados.nomeStruct != null)
            erro(no.linha, "'${no.nome}' trabalha com um array de 'octeto'")
        if (no.nome == "leia_ficheiro" && raiz(no.argumentos[1]) in constantes)
            erro(no.linha, "não se pode ler para um array 'const'")
        if (quantos == 3 && !ehInteiro(no.argumentos[2])) erro(no.linha, "o número de octetos a gravar tem de ser inteiro")
    }

    private fun fatia(no: ChamadaFuncao) {
        val (array, de, ate) = no.argumentos
        val tipo = tipoDe(array)
        if (array !is Identificador || tipo == null || !tipo.ehArray || tipo.ehArray2D)
            erro(no.linha, "só se tira uma fatia de um array simples (ex: dados[2..6])")
        for (limite in listOf(de, ate)) {
            if (!simples(limite)) erro(no.linha, "os limites de uma fatia são nomes, números ou contas simples")
            if (!ehInteiro(limite)) erro(no.linha, "os limites de uma fatia são inteiros")
            ver(limite)
        }
    }

    private fun simples(no: No): Boolean = when (no) {
        is Numero, is Identificador -> true
        is AcessoCampo -> simples(no.objeto)
        is ChamadaFuncao -> no.nome == "tamanho_de" && no.nome !in funcoes
        is OperacaoBinaria -> simples(no.esquerda) && simples(no.direita)
        else -> false
    }

    private fun chamada(no: ChamadaFuncao) {
        if (no.nome == "@crescer" || no.nome == "@ultimo") return
        if (no.nome == "@fatia") erro(no.linha, "uma fatia só pode ser passada a um parâmetro array de uma função tua")
        if (no.nome !in funcoes) ficheiro(no)
        val primeiro = (no.argumentos.firstOrNull() as? Identificador)?.nome
        if (no.nome == "libere" && no.nome !in funcoes) {
            if (primeiro in alocados) return
            if (no.argumentos.firstOrNull()?.let { tipoDe(it) }?.ehArray == true)
                erro(no.linha, "só se liberta um array no sítio onde foi criado com 'aloque'")
        }
        no.argumentos.forEachIndexed { i, a ->
            val p = funcoes[no.nome]?.parametros?.getOrNull(i)
            p?.let { destino(it.tipo, a, no.linha) }
            if (no.nome !in funcoes && (no.nome == "octeto_de" || no.nome == "corte") &&
                (no.argumentos.size != 1 || !ehInteiro(a))) erro(no.linha, "'${no.nome}' recebe um número inteiro")
            if (no.nome !in funcoes && no.nome.endsWith("_em_volta") &&
                (no.argumentos.size != 2 || classe(a).let { it == null || it == Classe.SINAL }))
                erro(no.linha, "'${no.nome}' recebe dois valores sem sinal ('inteiro positivo', 'octeto' ou um número)")
            val doFicheiro = no.nome !in funcoes && (no.nome == "leia_ficheiro" || no.nome == "grave_ficheiro")
            val passaArray = p?.tipo?.ehArray == true || (doFicheiro && i == 1) || (no.nome == "tamanho_de" && no.nome !in funcoes)
            if (passaArray && a is ChamadaFuncao && a.nome == "@fatia" && funcoes[no.nome]?.corpo != null) fatia(a)
            else if (!(passaArray && a is Identificador && a.nome in alocados)) ver(a)
        }
        if (no.nome !in funcoes && (no.nome == "copie" || no.nome == "junte"))
            no.argumentos.firstOrNull()?.let { semEscritaDirecta(it, no.linha) }
        val funcao = funcoes[no.nome]
        if (funcao == null) {
            if (no.nome == "tamanho_de" && (no.argumentos.size != 1 || tipoDe(no.argumentos[0])?.ehArray != true ||
                    tipoDe(no.argumentos[0])?.ehArray2D == true))
                erro(no.linha, "'tamanho_de' espera um array")
            return
        }
        if (funcao.parametros.any { it.tipo.ehArray } && funcao.parametros.size != no.argumentos.size)
            erro(no.linha, "'${no.nome}' espera ${funcao.parametros.size} argumento(s)")
        funcao.parametros.zip(no.argumentos).forEach { (p, a) ->
            val tipo = tipoDe(a)
            if (p.ehLista) {
                val nome = (a as? Identificador)?.nome
                if (nome == null || nome !in listas) erro(no.linha, "'${p.nome}' espera uma 'lista'")
                // se a lista crescer, muda de sítio: não pode ir duas vezes na mesma chamada
                if (no.argumentos.count { usa(it, nome) } > 1)
                    erro(no.linha, "'$nome' vai para 'altere lista': não a uses noutro argumento da mesma chamada")
            }
            if (!p.tipo.ehArray) {
                if (tipo?.ehArray == true) erro(no.linha, "'${p.nome}' não é um array")
                return@forEach
            }
            if (tipo == null || !tipo.ehArray || tipo.ehArray2D || tipo.base != p.tipo.base || tipo.nomeStruct != p.tipo.nomeStruct)
                erro(no.linha, "'${p.nome}' espera um array do mesmo tipo")
            if (!p.ehConstante && raiz(a) in constantes)
                erro(no.linha, "'${raiz(a)}' é 'const': só pode ir para um parâmetro 'const'")
        }
    }

    private fun usa(no: No, nome: String): Boolean =
        (no is Identificador && no.nome == nome) || filhos(no).any { usa(it, nome) }

    private fun ver(no: No?) {
        when (no) {
            null -> return
            is Identificador -> if (no.nome in alocados) erro(no.linha,
                "'${no.nome}' foi criado com 'aloque': usa-o por índice, passa-o a uma função ou liberta-o")
            is DeclaracaoVariavel -> declarar(no)
            is ComandoDeclaracoes -> no.declaracoes.forEach { declarar(it) }
            is ChamadaFuncao -> chamada(no)
            is ComandoLer -> {
                if (tipoDe(no.alvo)?.let { it.base == TipoDado.OCTETO && it.nomeStruct == null } == true)
                    erro(no.linha, "lê para um 'inteiro' e usa octeto_de(x)")
                ver(no.alvo); semEscritaDirecta(no.alvo, no.linha) }
            is Atribuicao -> { ver(no.alvo); ver(no.valor); destino(tipoDe(no.alvo), no.valor, no.linha) }
            is OperacaoBinaria -> {
                ver(no.esquerda); ver(no.direita)
                if (no.operador in operadoresBits) {
                    exigirInteiro(no.esquerda, no.operador, no.linha)
                    exigirInteiro(no.direita, no.operador, no.linha)
                    val a = classe(no.esquerda)
                    val b = classe(no.direita)
                    val semSinal = setOf(Classe.POSITIVO, Classe.OCTETO)
                    no.semSinal = a in semSinal
                    if (no.operador in setOf("&", "|", "^") &&
                        ((a == Classe.SINAL && b in semSinal) || (b == Classe.SINAL && a in semSinal)))
                        erro(no.linha, "não se misturam valores com e sem sinal em '${no.operador}'")
                }
            }
            is OperacaoUnaria -> {
                ver(no.operando)
                if (no.operador == "~") exigirInteiro(no.operando, "~", no.linha)
            }
            is AcessoIndice -> {
                if ((no.array as? Identificador)?.nome !in alocados) ver(no.array)
                ver(no.indice)
            }
            is AcessoCampo -> ver(no.objeto)
            is ArrayLiteral -> no.valores.forEach { ver(it) }
            is ComandoImprimir -> no.argumentos.forEach { ver(it) }
            is ExpressaoComando -> ver(no.expressao)
            is ComandoRetorna -> { ver(no.valor); no.valor?.takeUnless { it is ChamadaFuncao && it.nome == "@falhe" }?.let { destino(retorno, it, no.linha) } }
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
            is ComandoEnquanto -> { ver(no.condicao); bloco(no.corpo) }
            is ComandoFacaEnquanto -> { bloco(no.corpo); ver(no.condicao) }
            is ComandoPara -> {
                val antes = variaveis.toMutableMap()
                ver(no.inicializacao)
                ver(no.condicao)
                ver(no.incremento)
                bloco(no.corpo)
                variaveis = antes
            }
            is ComandoParaCada -> {
                val antes = variaveis.toMutableMap()
                if ((no.array as? Identificador)?.nome !in alocados) ver(no.array)
                variaveis[no.nomeElemento] = no.tipoElemento
                alocados.remove(no.nomeElemento)
                bloco(no.corpo)
                variaveis = antes
            }
            else -> return
        }
    }
}
