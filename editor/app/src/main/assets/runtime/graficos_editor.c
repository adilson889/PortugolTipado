/*
 * PortugolTipado - Superconjunto de Portugol que compila para C
 * Copyright (C) 2026  Adilson C. Rafael
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Runtime grafico do editor Android: em vez de desenhar, escreve comandos
 * na saida (cada um comeca pelo octeto 0x1E e acaba em '\n'). O editor
 * desenha e, em cada renderize, responde com o estado do toque e do teclado.
 */
#include "graficos.h"

#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

static struct {
    int criada, aberta, tamanho_texto;
    int largura, altura;
    int mouse_x, mouse_y, botoes;
    long inicio;
    unsigned char teclas[128];
} tc;

static long tc_agora(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec * 1000L + t.tv_nsec / 1000000L;
}

static void tc_erro(const char* funcao) {
    fprintf(stderr, "Erro grafico: %s chamada antes de abra_janela\n", funcao);
    exit(1);
}

static void tc_exigir(const char* funcao) {
    if (!tc.criada) tc_erro(funcao);
}

static void tc_comando(const char* formato, ...) {
    va_list args;
    va_start(args, formato);
    putchar(0x1E);
    vprintf(formato, args);
    putchar('\n');
    va_end(args);
}

/* texto numa so linha, para nao partir o comando */
static void tc_escrever_limpo(const char* s) {
    for (; s && *s; s++) putchar(*s == '\n' || *s == '\r' || *s == 0x1E ? ' ' : *s);
}

void tc_abra_janela(const char* titulo, int largura, int altura) {
    if (tc.criada) {
        fprintf(stderr, "Erro grafico: abra_janela chamada duas vezes\n");
        exit(1);
    }
    if (largura <= 0 || altura <= 0) {
        fprintf(stderr, "Erro grafico: abra_janela: o tamanho deve ser maior que zero\n");
        exit(1);
    }
    tc.criada = tc.aberta = 1;
    tc.tamanho_texto = 15;
    tc.largura = largura;
    tc.altura = altura;
    tc.inicio = tc_agora();
    putchar(0x1E);
    printf("J %d %d ", largura, altura);
    tc_escrever_limpo(titulo);
    putchar('\n');
    fflush(stdout);
}

void tc_feche_janela(void) {
    if (!tc.criada) return;
    tc_comando("F");
    fflush(stdout);
    tc.criada = tc.aberta = 0;
}

void tc_defina_titulo_janela(const char* titulo) {
    (void)titulo;
    tc_exigir("defina_titulo_janela");
}

static int tc_ambiente(const char* nome) {
    const char* v = getenv(nome);
    return v ? atoi(v) : 0;
}

int tc_largura_tela(void) { return tc_ambiente("TC_ECRA_L"); }
int tc_altura_tela(void)  { return tc_ambiente("TC_ECRA_A"); }
int tc_janela_aberta(void) { return tc.aberta; }

void tc_defina_cor(int r, int g, int b) {
    tc_exigir("defina_cor");
    tc_comando("C %d %d %d", r, g, b);
}

void tc_limpe(void) {
    tc_exigir("limpe");
    tc_comando("L");
}

void tc_desenhe_ponto(int x, int y) {
    tc_exigir("desenhe_ponto");
    tc_comando("P %d %d", x, y);
}

void tc_desenhe_linha(int x1, int y1, int x2, int y2) {
    tc_exigir("desenhe_linha");
    tc_comando("N %d %d %d %d", x1, y1, x2, y2);
}

void tc_desenhe_retangulo(int x, int y, int largura, int altura) {
    tc_exigir("desenhe_retangulo");
    tc_comando("R %d %d %d %d 0", x, y, largura, altura);
}

void tc_preencha_retangulo(int x, int y, int largura, int altura) {
    tc_exigir("preencha_retangulo");
    tc_comando("R %d %d %d %d 1", x, y, largura, altura);
}

void tc_desenhe_elipse(int x, int y, int largura, int altura) {
    tc_exigir("desenhe_elipse");
    tc_comando("E %d %d %d %d 0", x, y, largura, altura);
}

void tc_preencha_elipse(int x, int y, int largura, int altura) {
    tc_exigir("preencha_elipse");
    tc_comando("E %d %d %d %d 1", x, y, largura, altura);
}

void tc_defina_tamanho_texto(double tamanho) {
    tc_exigir("defina_tamanho_texto");
    if (tamanho <= 0.0) {
        fprintf(stderr, "Erro grafico: defina_tamanho_texto: o tamanho deve ser maior que zero\n");
        exit(1);
    }
    tc.tamanho_texto = (int)(tamanho + 0.5);
    tc_comando("S %d", tc.tamanho_texto);
}

void tc_desenhe_texto(int x, int y, const char* conteudo) {
    tc_exigir("desenhe_texto");
    putchar(0x1E);
    printf("T %d %d ", x, y);
    tc_escrever_limpo(conteudo);
    putchar('\n');
}

/* mesma estimativa do ecra grafico do editor */
int tc_largura_texto(const char* conteudo) {
    tc_exigir("largura_texto");
    int n = 0;
    for (; conteudo && *conteudo; conteudo++)
        if ((*conteudo & 0xC0) != 0x80) n++;
    return (int)(n * tc.tamanho_texto * 0.6);
}

int tc_altura_texto(const char* conteudo) {
    (void)conteudo;
    tc_exigir("altura_texto");
    return tc.tamanho_texto;
}

void tc_renderize(void) {
    char linha[512];
    tc_exigir("renderize");
    tc_comando("Q");
    fflush(stdout);
    if (!fgets(linha, sizeof linha, stdin)) exit(0);

    int lidos = 0;
    memset(tc.teclas, 0, sizeof tc.teclas);
    if (sscanf(linha, "%d %d %d %d%n", &tc.mouse_x, &tc.mouse_y, &tc.botoes, &tc.aberta, &lidos) < 4) return;
    char* p = linha + lidos;
    int tecla, n;
    while (sscanf(p, "%d%n", &tecla, &n) == 1) {
        if (tecla >= 0 && tecla < 128) tc.teclas[tecla] = 1;
        p += n;
    }
}

int tc_largura_janela(void) {
    tc_exigir("largura_janela");
    return tc.largura;
}

int tc_altura_janela(void) {
    tc_exigir("altura_janela");
    return tc.altura;
}

int tc_tecla_pressionada(int tecla) {
    tc_exigir("tecla_pressionada");
    if (tecla == TC_TECLA_ESC && !tc.aberta) return 1;
    return tecla >= 0 && tecla < 128 && tc.teclas[tecla];
}

int tc_mouse_x(void) { tc_exigir("mouse_x"); return tc.mouse_x; }
int tc_mouse_y(void) { tc_exigir("mouse_y"); return tc.mouse_y; }

int tc_botao_mouse_pressionado(int botao) {
    tc_exigir("botao_mouse_pressionado");
    return botao >= 1 && botao <= 3 && (tc.botoes >> (botao - 1)) & 1;
}

void tc_oculte_cursor(void) { tc_exigir("oculte_cursor"); }
void tc_exiba_cursor(void)  { tc_exigir("exiba_cursor"); }

long tc_tempo_decorrido(void) {
    return tc.criada ? tc_agora() - tc.inicio : 0;
}

void tc_aguarde(long ms) {
    if (ms <= 0) return;
    fflush(stdout);
    struct timespec t = { ms / 1000, (ms % 1000) * 1000000L };
    nanosleep(&t, NULL);
}
