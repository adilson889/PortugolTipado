# PortugolTipado

**Programa em português, compila para C, e os erros mais perigosos do C ficam pelo caminho.**

PortugolTipado é uma linguagem fortemente tipada que gera C legível, para correr onde houver um compilador de C.

## O que evita

| Erro clássico em C | Em PortugolTipado |
|---|---|
| Ler ou escrever fora do array | o programa pára e indica a linha |
| Usar memória depois de `free`, ou libertar duas vezes | não compila |
| Conta que ultrapassa o limite do tipo, ou divisão por zero | o programa pára e indica a linha |
| Array sem valor inicial | não compila |
| Função que acaba sem devolver valor | não compila |
| Erro devolvido e ignorado | não compila |
| Caso esquecido numa enumeração | não compila |

## Exemplo

Ler dados que vêm de fora é onde o C mais falha. Aqui, um tamanho falso é um erro que tem de ser tratado:

```portugol
funcao abra(const octeto fluxo[], inteiro onde, altere lista octeto dados): inteiro falivel {
    se (onde + 2 > tamanho_de(fluxo)) {
        falhe "cabeçalho cortado"
    }
    inteiro tamanho = fluxo[onde + 1]
    inteiro fim = onde + 2 + tamanho
    se (fim >= tamanho_de(fluxo)) {
        falhe "o tamanho anunciado é maior do que os dados"
    }
    se (soma(fluxo[onde + 2..fim]) != fluxo[fim]) {
        falhe "soma de verificação errada"
    }
    para cada (inteiro i em onde + 2..fim) {
        dados.acrescente(fluxo[i])
    }
    retorne fim + 1
}
```

```
teste um tamanho falso é recusado: ok
texto com 3 octetos
recusado: o tamanho anunciado é maior do que os dados
1 pacote(s), 3 octetos
```

Programa completo: [exemplos/destaque/pacotes.port](exemplos/destaque/pacotes.port).

Para algo maior, há uma [zlib escrita na linguagem](exemplos/zlib/zlib.port) que lê dados da zlib original (Huffman dinâmico ainda por fazer).

## Começar

Precisa de Java 17, Gradle e `gcc`.

```sh
cd core && gradle fatJar
java -jar build/libs/port.jar -o pacotes.c ../exemplos/destaque/pacotes.port
gcc pacotes.c -o pacotes -lm
./pacotes
```

A opção `--tipagem=segura` torna mais rigorosas as verificações de tipos e textos. Programas com `inclua graficos` precisam de SDL2 e SDL2_ttf.

## Editores

- [Plugin para o CodeAssist](plugin/README.md) (Android)
- [Extensão para VS Code](extensao-vscode/README.md)

## Documentação

[Manual](doc/MANUAL.md) · [Referência completa](doc/referencia-completa.md) · [Tutoriais](doc/tutorial/) · [Índice](doc/README.md) · [Contribuir](doc/mais/contribuir.md)

## Estrutura

| Pasta | Conteúdo |
|---|---|
| `core/` | motor da linguagem |
| `exemplos/` | programas de exemplo |
| `doc/` | manual e tutoriais |
| `modelos/` | modelos para gerar executáveis e APK |
| `tests/`, `testes/` | testes |

## Licença

GPL v3.0
