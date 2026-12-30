/* 
AUTOR: MENTE MIRANTE (mirante666)
DATA: 28/12/2026
*/

// Gerador de QR code (versão 3, correcção L, até 53 octetos) que grava um PNG.
// Sem bibliotecas: Reed-Solomon, CRC-32 e zlib feitos na linguagem.

// https://github.com/adilson889/PortugolTipado
const octeto LINK[] = {104, 116, 116, 112, 115, 58, 47, 47, 103, 105, 116, 104, 117, 98, 46, 99, 111, 109, 47, 97, 100, 105, 108, 115, 111, 110, 56, 56, 57, 47, 80, 111, 114, 116, 117, 103, 111, 108, 84, 105, 112, 97, 100, 111}

// nível L com máscara 0, do bit menos significativo para o mais
const inteiro FORMATO[] = {0, 0, 1, 0, 0, 0, 1, 1, 1, 1, 1, 0, 1, 1, 1}
const inteiro PESO[] = {128, 64, 32, 16, 8, 4, 2, 1}

const octeto IHDR[] = {73, 72, 68, 82}
const octeto IDAT[] = {73, 68, 65, 84}
const octeto IEND[] = {73, 69, 78, 68}
const octeto ASSINATURA[] = {137, 80, 78, 71, 13, 10, 26, 10}

// multiplicação no corpo GF(256) usado pelo QR
funcao multiplique(inteiro positivo a, inteiro positivo b): inteiro positivo {
    inteiro positivo r = 0
    inteiro positivo x = a
    inteiro positivo y = b
    enquanto (y > 0) {
        se (y % 2 == 1) {
            r ^= x
        }
        x = x * 2
        se (x >= 256) {
            x ^= 0x11D
        }
        y = y / 2
    }
    retorne r
}

funcao codifique(altere lista octeto dados): vazio {
    inteiro n = tamanho_de(LINK)
    dados.acrescente(corte(64 + n / 16))
    inteiro resto = n % 16
    para (inteiro i = 0; i < n; i++) {
        inteiro b = LINK[i]
        dados.acrescente(corte(resto * 16 + b / 16))
        resto = b % 16
    }
    dados.acrescente(corte(resto * 16))

    inteiro enche = 236
    enquanto (tamanho_de(dados) < 55) {
        dados.acrescente(corte(enche))
        enche = 253 - enche
    }
}

// junta aos dados os 15 octetos de Reed-Solomon
funcao proteja(altere lista octeto dados): vazio {
    inteiro positivo gerador[15] = {0}
    gerador[14] = 1
    inteiro positivo raiz = 1
    para (inteiro i = 0; i < 15; i++) {
        para (inteiro j = 0; j < 15; j++) {
            gerador[j] = multiplique(gerador[j], raiz)
            se (j < 14) {
                gerador[j] ^= gerador[j + 1]
            }
        }
        raiz = multiplique(raiz, 2)
    }

    inteiro positivo sobra[15] = {0}
    para (inteiro i = 0; i < 55; i++) {
        inteiro positivo factor = dados[i] ^ sobra[0]
        para (inteiro j = 0; j < 14; j++) {
            sobra[j] = sobra[j + 1]
        }
        sobra[14] = 0
        para (inteiro j = 0; j < 15; j++) {
            sobra[j] ^= multiplique(gerador[j], factor)
        }
    }
    para (inteiro j = 0; j < 15; j++) {
        dados.acrescente(corte(sobra[j]))
    }
}

// pinta um módulo do desenho fixo
funcao marque(octeto mapa[], octeto fixo[], inteiro x, inteiro y, inteiro escuro): vazio {
    se (x >= 0 && x < 29 && y >= 0 && y < 29) {
        inteiro p = y * 29 + x
        fixo[p] = 1
        se (escuro == 1) {
            mapa[p] = 1
        } senao {
            mapa[p] = 0
        }
    }
}

funcao quadrado(octeto mapa[], octeto fixo[], inteiro cx, inteiro cy, inteiro raio): vazio {
    para (inteiro dy = -raio; dy <= raio; dy++) {
        para (inteiro dx = -raio; dx <= raio; dx++) {
            inteiro d = absoluto_int(dx)
            se (absoluto_int(dy) > d) {
                d = absoluto_int(dy)
            }
            inteiro escuro = 1
            se (raio == 4 && (d == 2 || d == 4)) {
                escuro = 0
            }
            se (raio == 2 && d == 1) {
                escuro = 0
            }
            marque(mapa, fixo, cx + dx, cy + dy, escuro)
        }
    }
}

funcao desenho_fixo(octeto mapa[], octeto fixo[]): vazio {
    para (inteiro i = 0; i < 29; i++) {
        inteiro escuro = 1 - i % 2
        marque(mapa, fixo, 6, i, escuro)
        marque(mapa, fixo, i, 6, escuro)
    }

    // os três cantos grandes e o quadrado de alinhamento
    quadrado(mapa, fixo, 3, 3, 4)
    quadrado(mapa, fixo, 25, 3, 4)
    quadrado(mapa, fixo, 3, 25, 4)
    quadrado(mapa, fixo, 22, 22, 2)

    // informação de formato, em duas cópias
    para (inteiro i = 0; i < 6; i++) {
        marque(mapa, fixo, 8, i, FORMATO[i])
    }
    marque(mapa, fixo, 8, 7, FORMATO[6])
    marque(mapa, fixo, 8, 8, FORMATO[7])
    marque(mapa, fixo, 7, 8, FORMATO[8])
    para (inteiro i = 9; i < 15; i++) {
        marque(mapa, fixo, 14 - i, 8, FORMATO[i])
    }
    para (inteiro i = 0; i < 8; i++) {
        marque(mapa, fixo, 28 - i, 8, FORMATO[i])
    }
    para (inteiro i = 8; i < 15; i++) {
        marque(mapa, fixo, 8, 14 + i, FORMATO[i])
    }
    marque(mapa, fixo, 8, 21, 1)
}

// percorre o QR em ziguezague, de baixo para cima e da direita para a esquerda
funcao preencha(octeto mapa[], octeto fixo[], octeto dados[]): vazio {
    inteiro bit = 0
    inteiro total = tamanho_de(dados) * 8
    inteiro direita = 28
    enquanto (direita >= 1) {
        se (direita == 6) {
            direita = 5
        }
        para (inteiro v = 0; v < 29; v++) {
            para (inteiro j = 0; j < 2; j++) {
                inteiro x = direita - j
                inteiro y = v
                se (((direita + 1) / 2) % 2 == 0) {
                    y = 28 - v
                }
                inteiro p = y * 29 + x
                se (fixo[p] == 0) {
                    inteiro valor = 0
                    se (bit < total) {
                        valor = (dados[bit / 8] / PESO[bit % 8]) % 2
                        bit++
                    }
                    // máscara 0
                    se ((x + y) % 2 == 0) {
                        valor = 1 - valor
                    }
                    mapa[p] = corte(valor)
                }
            }
        }
        direita -= 2
    }
}

funcao adler32(const octeto d[]): inteiro positivo {
    inteiro positivo a = 1
    inteiro positivo b = 0
    para cada (octeto x em d) {
        a = (a + x) % 65521
        b = (b + a) % 65521
    }
    retorne b * 65536 + a
}

funcao escreva_32(inteiro positivo n, altere lista octeto saida): vazio {
    saida.acrescente(corte(n >> 24))
    saida.acrescente(corte(n >> 16))
    saida.acrescente(corte(n >> 8))
    saida.acrescente(corte(n))
}

// zlib com blocos sem compressão
funcao comprima(const octeto d[], altere lista octeto saida): vazio {
    saida.acrescente(0x78)
    saida.acrescente(0x01)

    inteiro pos = 0
    faca {
        inteiro n = tamanho_de(d) - pos
        se (n > 65535) {
            n = 65535
        }
        se (pos + n == tamanho_de(d)) {
            saida.acrescente(1)
        } senao {
            saida.acrescente(0)
        }
        saida.acrescente(corte(n))
        saida.acrescente(corte(n / 256))
        saida.acrescente(corte(65535 - n))
        saida.acrescente(corte((65535 - n) / 256))
        para cada (inteiro i em 0..n) {
            saida.acrescente(d[pos + i])
        }
        pos += n
    } enquanto (pos < tamanho_de(d))

    inteiro positivo soma = adler32(d)
    escreva_32(soma, saida)
}

funcao crc32(inteiro positivo inicial, const octeto d[]): inteiro positivo {
    inteiro positivo c = inicial
    para cada (octeto x em d) {
        c ^= x
        para (inteiro k = 0; k < 8; k++) {
            se (c % 2 == 1) {
                c = (c / 2) ^ 0xEDB88320
            } senao {
                c = c / 2
            }
        }
    }
    retorne c
}

funcao bloco_png(const octeto nome[], const octeto d[], altere lista octeto png): vazio {
    inteiro positivo tamanho = 0
    para cada (octeto x em d) {
        tamanho++
    }
    escreva_32(tamanho, png)

    para cada (octeto x em nome) {
        png.acrescente(x)
    }
    para cada (octeto x em d) {
        png.acrescente(x)
    }

    inteiro positivo c = crc32(0xFFFFFFFF, nome)
    c = crc32(c, d)
    c ^= 0xFFFFFFFF
    escreva_32(c, png)
}

teste "o CRC-32 do fim de um PNG" {
    inteiro positivo c = crc32(0xFFFFFFFF, IEND)
    c ^= 0xFFFFFFFF
    confirme(c == 0xAE426082)
}

funcao inicio() {
    lista octeto dados
    adie libere(dados)
    codifique(dados)
    proteja(dados)

    octeto mapa[841] = {0}
    octeto fixo[841] = {0}
    desenho_fixo(mapa, fixo)
    preencha(mapa, fixo, dados)

    // imagem a preto e branco, 1 bit por pixel: cada módulo ocupa 8 x 8,
    // por isso um octeto inteiro é um módulo (37 com a margem)
    lista octeto pixeis
    adie libere(pixeis)
    para (inteiro y = 0; y < 296; y++) {
        pixeis.acrescente(0)
        para (inteiro coluna = 0; coluna < 37; coluna++) {
            inteiro mx = coluna - 4
            inteiro my = y / 8 - 4
            logico preto = falso
            se (mx >= 0 && mx < 29 && my >= 0 && my < 29) {
                preto = mapa[my * 29 + mx] == 1
            }
            se (preto) {
                pixeis.acrescente(0)
            } senao {
                pixeis.acrescente(255)
            }
        }
    }

    // cabeçalho: 296 x 296, 1 bit, cinzentos
    lista octeto cabecalho
    adie libere(cabecalho)
    escreva_32(296, cabecalho)
    escreva_32(296, cabecalho)
    cabecalho.acrescente(1)
    para (inteiro i = 0; i < 4; i++) {
        cabecalho.acrescente(0)
    }

    lista octeto comprimido
    adie libere(comprimido)
    comprima(pixeis, comprimido)

    lista octeto vazia
    adie libere(vazia)

    lista octeto png
    adie libere(png)
    para cada (inteiro i em 0..8) {
        png.acrescente(ASSINATURA[i])
    }
    bloco_png(IHDR, cabecalho, png)
    bloco_png(IDAT, comprimido, png)
    bloco_png(IEND, vazia, png)

    inteiro total = tamanho_de(png)
    octeto ficheiro[] = aloque(total)
    adie libere(ficheiro)
    para (inteiro i = 0; i < total; i++) {
        ficheiro[i] = png[i]
    }

    logico gravado = grave_ficheiro("qr.png", ficheiro, total)
    se (gravado) {
        escreva("qr.png gravado (", total, " octetos)\n")
    } senao {
        escreva("não foi possível gravar o qr.png\n")
    }
}
