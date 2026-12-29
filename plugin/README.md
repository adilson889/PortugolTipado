# Plugin PortugolTipado para o CodeAssist

Junta ficheiros `.port` ao [CodeAssist](https://github.com/tyron12233/CodeAssist): cores, erros ao escrever, execução e geração de C.

## Instalar

1. Descarregue o [portugol-plugin.apk](https://github.com/adilson889/PortugolTipado/releases/download/plugin-dev/portugol-plugin.apk) e instale-o.
2. No CodeAssist, active-o em **Plugins**.

Para actualizar, desinstale primeiro a versão anterior.

## Usar

Na seta ao lado do botão de executar:

- **Run ficheiro.port** corre o programa com o interpretador.
- **Gerar C de ficheiro.port** cria o `.c` na mesma pasta.

Aparecem os ficheiros que têm `inicio`.

## Compilar o C

Instale o plugin NDK do CodeAssist, crie um projecto **C/C++ Console App** em C, gere o C para a pasta do `main.c` e apague o `main.c` de exemplo.

## Limites

O **Run** não executa código C incluído com `inclua "x.c"` nem abre gráficos.

## Compilar o plugin

```sh
cd plugin && ./gradlew assembleRelease
```
