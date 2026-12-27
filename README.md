# PortugolTipado

## Documentação

[Manual](doc/MANUAL.md) · [Tutoriais](doc/tutorial/) · [Índice](doc/README.md) · [Contribuir](doc/mais/contribuir.md)

## Objetivo

O PortugolTipado leva o Portugol para além do ensino de lógica. Mantém a sintaxe em português, acrescenta tipagem forte e compila para C nativo e legível, para que seja possível criar programas reais com o ecossistema C.

## Exemplo

```portugol
funcao dobro(const inteiro x): inteiro {
    retorne x * 2
}

funcao inicio() {
    const inteiro notas[3] = {10, 15, 20}
    inteiro soma = 0

    para (inteiro i = 0; i < 3; i++) {
        soma = soma + notas[i]
    }

    escreva("soma = ", soma, "\n")
    escreva("dobro = ", dobro(soma), "\n")
}
```

Há uma zlib simples escrita na linguagem em [exemplos/zlib](exemplos/zlib/zlib.port).

## Usar

Precisa de Java 17, Gradle e `gcc`.

```sh
cd core && gradle fatJar
java -jar build/libs/port.jar -o programa.c programa.port
gcc programa.c -o programa -lm
```

Com `--tipagem=segura` ativam-se verificações de tipos e de textos mais rigorosas.

Programas com `inclua graficos` precisam também de SDL2 e SDL2_ttf.

## Estrutura

| Pasta | Conteúdo |
|---|---|
| `core/` | motor da linguagem |
| `modelos/` | modelos para gerar executáveis e APK |
| `exemplos/` | programas de exemplo |
| `doc/` | manual e tutoriais |
| `tests/`, `testes/` | testes |

## Licença

GPL v3.0
