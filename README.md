<div align="center">

# PortugolTipado

**Programa em português, compila para C, e os erros mais perigosos do C ficam pelo caminho.**

[![VS Code](https://img.shields.io/badge/VS_Code-Marketplace-007ACC?style=for-the-badge)](https://marketplace.visualstudio.com/items?itemName=adilson889.portugoltipado)
[![CodeAssist](https://img.shields.io/badge/CodeAssist-Plugin_Android-3DDC84?style=for-the-badge)](https://github.com/adilson889/PortugolTipado/releases/download/plugin-dev/portugol-plugin.apk)
[![Licença](https://img.shields.io/badge/Licen%C3%A7a-GPL_v3.0-blue?style=for-the-badge)](LICENSE)

</div>

PortugolTipado é uma linguagem fortemente tipada que gera C legível, para correr onde houver um compilador de C.

<p align="center">
  <img src="doc/imagens/codeassist.jpg" alt="Plugin PortugolTipado no CodeAssist a correr o exemplo da zlib" width="100%">
</p>

## Instalar

Escolha onde quer programar e abra a secção correspondente.

<details open>
<summary><b>VS Code</b></summary>

<br>

Cores, erros ao abrir e ao guardar, **Gerar C** e **Executar** para ficheiros `.port`.

1. Abra o Quick Open (`Ctrl+P`).
2. Execute `ext install adilson889.portugoltipado`.

Também pode instalar a partir do [Marketplace](https://marketplace.visualstudio.com/items?itemName=adilson889.portugoltipado) ou do [ficheiro VSIX](https://github.com/adilson889/PortugolTipado/releases/download/vscode-dev/portugoltipado.vsix) (versão de testes).

Precisa de Java 17 ou superior. Para executar, precisa também de `gcc`. [Mais detalhes](extensao-vscode/README.md).

</details>

<details>
<summary><b>CodeAssist (Android)</b></summary>

<br>

Cores, erros ao escrever, execução e geração de C no telemóvel.

1. Descarregue o [portugol-plugin.apk](https://github.com/adilson889/PortugolTipado/releases/download/plugin-dev/portugol-plugin.apk) e instale-o.
2. No [CodeAssist](https://github.com/tyron12233/CodeAssist), active-o em **Plugins**.

Para actualizar, desinstale primeiro a versão anterior. [Mais detalhes](plugin/README.md).

</details>

<details>
<summary><b>Linha de comandos</b></summary>

<br>

Precisa de Java 17, Gradle e `gcc`.

```sh
cd core && gradle fatJar
java -jar build/libs/port.jar -o pacotes.c ../exemplos/destaque/pacotes.port
gcc pacotes.c -o pacotes -lm
./pacotes
```

A opção `--tipagem=segura` torna mais rigorosas as verificações de tipos e textos. Programas com `inclua graficos` precisam de SDL2 e SDL2_ttf.

</details>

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

## Exemplos

| Pasta | Descrição | Autor |
|---|---|---|
| [destaque](exemplos/destaque) | Lê pacotes de dados e recusa tamanhos falsos ou somas erradas | Adilson Rafael |
| [qr-code](exemplos/qr-code) | Gera um QR code e grava-o em PNG, sem bibliotecas | Mente Mirante (mirante666) |
| [zlib](exemplos/zlib) | zlib simplificada: comprime em blocos diretos e descomprime Huffman fixo | Adilson Rafael |
| [brainfuck](exemplos/brainfuck) | Interpretador de Brainfuck | Claude |
| [musica](exemplos/musica) | Grava a "Ode à Alegria" em WAV, sem bibliotecas | Claude |
| [regra30](exemplos/regra30) | Autómato celular (regra 30) numa imagem PBM | Claude |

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


## Documentação

| Página | Descrição |
|---|---|
| [Índice](doc/README.md) | Por onde começar e lista dos capítulos |
| [Manual](doc/MANUAL.md) | Uma página para consulta rápida |
| [Referência completa](doc/referencia-completa.md) | Toda a sintaxe, incluindo `lista`, `falivel` e `teste` |
| [Tutoriais](doc/tutorial/) | Lições por tema: tipos, laços, funções, vectores e APK |
| [Contribuir](doc/mais/contribuir.md) | Como ajudar, com ou sem código |

## Estrutura

| Pasta | Conteúdo |
|---|---|
| `core/` | motor da linguagem |
| `exemplos/` | programas de exemplo |
| `doc/` | manual e tutoriais |
| `modelos/` | modelos para gerar executáveis e APK |
| `tests/`, `testes/` | testes |

## Licença

Distribuído sob a licença [GPL v3.0](LICENSE).