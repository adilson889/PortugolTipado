package co.adilson889.typec.validador

import co.adilson889.typec.ast.*

/** Uma função 'falivel' só se chama com 'tente': o erro nunca é ignorado. */
class ChecagemFalhas(private val fonte: String) {
    private var funcoes = mapOf<String, DeclaracaoFuncao>()

    fun validar(programa: Programa, modulos: List<Programa>) {
        funcoes = (modulos.flatMap { it.declaracoesGlobais } + programa.declaracoesGlobais)
            .filterIsInstance<DeclaracaoFuncao>().associateBy { it.nome }
        funcoes = mapOf("interprete_inteiro" to TipoDado.INTEIRO, "interprete_decimal" to TipoDado.DUPLO)
            .mapValues { (nome, tipo) -> DeclaracaoFuncao(Tipo(tipo), nome, emptyList(), null, null, 0, falivel = true) } + funcoes
        programa.declaracoesGlobais.filterIsInstance<DeclaracaoFuncao>().forEach { f -> f.corpo?.forEach { ver(it) } }
        programa.inicio?.comandos?.forEach { ver(it) }
    }

    private fun erro(linha: Int, mensagem: String): Nothing = throw ErroValidacao(mensagem, linha, fonte)

    private fun ver(no: No) {
        if (no is ChamadaFuncao) {
            val falivel = funcoes[no.nome]?.falivel == true
            if (falivel && !no.tentada) erro(no.linha, "'${no.nome}' pode falhar: chama-a com 'tente'")
            if (!falivel && no.tentada) erro(no.linha, "'${no.nome}' não é 'falivel': tira o 'tente'")
        }
        if (no is DeclaracaoVariavel) {
            val c = no.valorInicial as? ChamadaFuncao
            val f = c?.takeIf { it.tentada }?.let { funcoes[it.nome] }
            if (f != null && f.falivel && f.tipoRetorno != no.tipo)
                erro(no.linha, "'${no.nome}' tem de ter o mesmo tipo que '${f.nome}' devolve")
        }
        if (no is ExpressaoComando) {
            val c = no.expressao as? ChamadaFuncao
            if (c != null && c.tentada && funcoes[c.nome]?.tipoRetorno?.base.let { it != null && it != TipoDado.VAZIO })
                erro(no.linha, "guarda o resultado de '${c.nome}' numa variável")
        }
        filhos(no).forEach { ver(it) }
    }
}
