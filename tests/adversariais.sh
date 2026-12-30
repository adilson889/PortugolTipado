#!/usr/bin/env bash
# Programas que o compilador tem de recusar, cada um com a mensagem esperada.
set -u
PORT_JAR="${PORT_JAR:-core/build/libs/port.jar}"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
falhas=0

recusar() {
    local caso="$1" mensagem="$2" codigo="$3"
    printf '%s\n' "$codigo" > "$TMP/$caso.port"
    if java -jar "$PORT_JAR" -o "$TMP/$caso.c" "$TMP/$caso.port" >"$TMP/$caso.log" 2>&1; then
        echo "FALHOU $caso: foi aceite" >&2; falhas=1
    elif ! grep -qF -- "$mensagem" "$TMP/$caso.log"; then
        echo "FALHOU $caso: mensagem diferente" >&2; cat "$TMP/$caso.log" >&2; falhas=1
    else
        echo "OK (recusado): $caso"
    fi
}

A='estrutura Aluno {
    texto nome
    inteiro nota
}'

recusar escreva_array "'escreva' não aceita um array inteiro" 'funcao inicio() {
    texto n[2] = {"a", "b"}
    escreva(n)
}'
recusar campos_a_menos "tem 2 campo(s) e recebeu 1" "$A"'
funcao inicio() {
    Aluno a = {"Ana"}
    escreva(a.nota)
}'
recusar campo_de_outro_tipo "não é do tipo do campo" "$A"'
funcao inicio() {
    lista Aluno t
    t.acrescente({1, "x"})
}'
recusar texto_local_na_lista "vive mais tempo do que o texto" "$A"'
funcao inicio() {
    lista Aluno t
    se (verdadeiro) {
        texto n
        leia(n)
        t.acrescente({n, 1})
    }
}'
recusar falivel_sem_tente "pode falhar" 'funcao inicio() {
    inteiro n = interprete_inteiro("1")
    escreva(n)
}'
recusar tipo_da_conversao "tem de ter o mesmo tipo" 'funcao inicio() {
    real d = tente interprete_decimal("1") senao (erro) {
        retorne
    }
    escreva(d)
}'
recusar utf8_sem_texto "recebe um 'texto'" 'funcao inicio() {
    escreva(conte_caracteres(1))
}'
recusar usado_sem_valor "foi usado sem ter valor" 'funcao inicio() {
    inteiro x
    escreva(x)
}'
recusar divisao_por_zero "divisão por zero" 'funcao inicio() {
    escreva(1 / 0)
}'
recusar libere_duas_vezes "já foi libertado" 'funcao inicio() {
    inteiro v[] = aloque(2)
    libere(v)
    libere(v)
}'

exit $falhas
