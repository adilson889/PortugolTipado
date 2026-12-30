# PortugolTipado - Manual Oficial da Sintaxe

Superconjunto do Portugol, fortemente tipado, que gera código C. Este manual segue o motor atual.

**Para começar**

- Escreve o programa num ficheiro `.port` (ou `.por`, se for Portugol clássico: secção 17).
- Todo programa executável tem `inicio()` (secção 2).
- Quando o Portugol clássico e o C discordam, vale o C: os erros saem em português, antes de chegar ao `gcc`.
- Todas as palavras reservadas são escritas por extenso, em português, sem abreviações.

---

## 1. Tipos e variáveis

| PortugolTipado | C | Descrição |
|---|---|---|
| `inteiro` | `int` | número inteiro |
| `real` | `float` | decimal |
| `duplo` | `double` | decimal de precisão dupla |
| `texto` | `char*` | cadeia de caracteres |
| `caractere` | `char` | um único caractere |
| `logico` | `int` (0/1) | verdadeiro ou falso |
| `vazio` | `void` | só como tipo de retorno |
| `tempo` | `time_t` | instante de tempo |

### Tipos compostos

Duas palavras soltas, como em C:

| PortugolTipado | C |
|---|---|
| `inteiro longo` | `long int` |
| `inteiro longo longo` | `long long int` |
| `inteiro curto` | `short int` |
| `inteiro positivo` | `unsigned int` |
| `duplo longo` | `long double` |

### Declarar

```
inteiro x = 10
real altura = 1.75
texto nome = "Adilson"
caractere letra = 'A'
logico ativo = verdadeiro
```

Regras:

- O tipo é sempre explícito. Não há inferência.
- Não se escreve `;`.
- Nomes: letras, dígitos e `_`, sem começar por dígito.
- `verdadeiro` e `falso` também se escrevem `V` e `F`. Por isso `V` e `F` são reservados e não servem de nome de variável.
- Números decimais usam ponto: `1.75`.

### Varias variáveis do mesmo tipo

```
inteiro a, b, c
inteiro contador = 0, limite = 10
```

### Grupo de declarações

O tipo é escrito uma vez; a vírgula entre itens é opcional.

```
inteiro { x, y, z }
real { r = 1.5, s }

const inteiro {
    LARGURA = 800
    ALTURA = 600
}
```

As chaves **não** criam escopo: as variáveis valem no bloco onde o grupo está. Num grupo `const`, todo item precisa de valor. Um grupo vazio é erro.

### Constantes (`const`)

`const` vem antes do tipo e exige valor inicial.

```
const inteiro TAXA = 85
const inteiro notas[3] = {1, 2, 3}
```

| Situação | Mensagem |
|---|---|
| `const` sem valor | `'const' precisa de um valor inicial (ex: const inteiro Z = 0)` |
| `const` na inicialização do `para` | `'const' não pode ser usado na inicialização do 'para' (a variável de controle muda a cada volta)` |
| Alterar uma constante (`TAXA = 2`, `TAXA++`, `notas[0] = 9`) | `não é possível alterar 'TAXA': foi declarada como 'const'` |
| Passar constante a parâmetro `altere` | `'TAXA' foi declarada como 'const' e não pode ser passada para o parâmetro 'x' (alterar) da função 'dobrar'` |

Limite: `const` não vale em campos de `estrutura` nem fora de funções (excepto nos ficheiros `.declare.port`, secção 4).

### Entrada de dados com `texto`

Uma variável `texto` local recebe um buffer fixo de 256 caracteres. Não há `malloc` nem vazamento.

---

## 2. Estrutura do programa

```
inicio() {
    ...
}
```

Também se aceita `funcao inicio() { ... }`, com o mesmo resultado.

Fora de `inicio` só podem existir: `inclua`, `estrutura` e `funcao`. **Não há variáveis globais.**

Um ficheiro sem `inicio` é um **módulo** (só biblioteca, sem ponto de entrada). Ver secção 4.

Blocos usam chaves `{}`. Os `#include` essenciais entram sozinhos, conforme o que o programa usa.

---

## 3. Escrever e ler

### `escreva`

Mistura texto e valores por vírgula. O formato (`%d`, `%f`...) é escolhido pelo tipo da variável.

```
inteiro x = 10
escreva("x = ", x, "\n")
```

| Tipo | Formato |
|---|---|
| `inteiro` | `%d` |
| `real` | `%f` |
| `duplo` | `%lf` |
| `texto` | `%s` |
| `caractere` | `%c` |

`\n` e `\t` funcionam como em C.

### `leia`

```
inteiro idade
leia(idade)
```

O `leia` lê a linha inteira e valida o formato e o intervalo do tipo. Se a entrada for inválida, escreve `Entrada invalida, tente novamente: ` e repete. Se a entrada terminar, o programa termina com erro.

---

## 4. Bibliotecas e módulos (`inclua`)

### Bibliotecas padrão

O nome em `inclua` é em português:

| `inclua` | Cabeçalho C | Conteúdo |
|---|---|---|
| `matematica` | `math.h` | secção 5 |
| `texto` | `string.h` | secção 6 |
| `caracteres` | `ctype.h` | secção 8 |
| `tempo` | `time.h` | secção 9 |
| `graficos` | `graficos.h` | secção 16 |

O nome C direto (`inclua math`) também é aceite.

As bibliotecas **`stdlib` e `stdio` são automáticas**: nunca se escreve `inclua` para elas.

Usar uma função (ou `PI`/`E`) sem o `inclua` certo dá erro:

```
'raiz' é da biblioteca 'matematica': falta 'inclua matematica' no início do ficheiro
```

### Módulos locais

Um ficheiro `.port` sem `inicio` pode ser incluído por outro, com caminho entre aspas e sem extensão:

```
inclua "base/core/base_core"
```

As funções e estruturas do módulo ficam visíveis no ficheiro que o inclui.

### Bibliotecas externas

Uma biblioteca C que não é do mapa padrão entra com o nome do cabeçalho, sem `.h`, e pode ter barras. O nome segue como foi escrito:

```
inclua SDL2/SDL
```

Gera `#include <SDL2/SDL.h>`. Para chamar as funções dela, declara-as (ver "Funções externas", secção 13).

### Ficheiros de declarações (`.declare.port`)

Descrevem uma biblioteca C sem a implementar. Só aceitam declarações externas e estruturas: sem corpo e sem `inicio`.

```
funcao raiz(real x): real = sqrt
```

Depois do `=` vai o nome real da função em C (apelido).

Também aceitam `inclua`, tipos opacos e constantes sem valor (o valor está no C):

```
inclua stdio

tipo Ficheiro = FILE

const inteiro EOF

funcao abrir(texto nome, texto modo): Ficheiro = fopen
funcao fechar(Ficheiro f): inteiro = fclose
```

```
inclua "c.declare"

inicio() {
    Ficheiro f = abrir("notas.txt", "r")
    se (existe(f)) {
        fechar(f)
    }
}
```

Um tipo opaco é um ponteiro no C (`FILE*`). Só se guarda, passa a funções e testa com `existe`. Não tem contas, não se escreve nem se lê, e ainda não pode ser array nem campo de estrutura.

Um `.declare.port` (ou o próprio programa) também pode incluir um ficheiro `.c` teu. O conteúdo é copiado para o C gerado.

`x.c`:

```c
#include <stdio.h>

void saudar(const char *nome) {
    printf("ola %s\n", nome);
}
```

`programa.port`:

```portugol
inclua "x.c"

funcao saudar(texto nome): vazio

funcao inicio() {
    saudar("Adilson")     // ola Adilson
}
```

O validador confere as chamadas pela declaração, mas não verifica o código C. O interpretador não executa C.

Erros:

- `um ficheiro '.declare.port' só declara funções de biblioteca: não pode ter 'inicio'`
- `a função 'X' tem corpo: num ficheiro '.declare.port' só se declara a função, sem corpo`

---

## 5. Biblioteca `matematica`

Exige `inclua matematica`. Só o nome muda; a assinatura segue o C (`duplo`).

| PortugolTipado | C | Descrição |
|---|---|---|
| `raiz(x)` | `sqrt` | raiz quadrada |
| `raiz_cubica(x)` | `cbrt` | raiz cúbica |
| `potencia(x, y)` | `pow` | x elevado a y |
| `absoluto(x)` | `fabs` | valor absoluto (decimal) |
| `piso(x)` | `floor` | arredonda para baixo |
| `teto(x)` | `ceil` | arredonda para cima |
| `arredondar(x)` | `round` | arredonda ao mais próximo |
| `truncar(x)` | `trunc` | corta a parte decimal |
| `seno(x)` | `sin` | seno (radianos) |
| `cosseno(x)` | `cos` | cosseno |
| `tg(x)` | `tan` | tangente |
| `arcsen(x)` | `asin` | arco seno |
| `arcos(x)` | `acos` | arco cosseno |
| `arctg(x)` | `atan` | arco tangente |
| `arctg2(y, x)` | `atan2` | arco tangente de y/x |
| `senh(x)` | `sinh` | seno hiperbólico |
| `cosh(x)` | `cosh` | cosseno hiperbólico |
| `tgh(x)` | `tanh` | tangente hiperbólica |
| `exponencial(x)` | `exp` | e elevado a x |
| `logaritmo(x)` | `log` | logaritmo natural |
| `logaritmo10(x)` | `log10` | logaritmo base 10 |
| `logaritmo2(x)` | `log2` | logaritmo base 2 |
| `resto(x, y)` | `fmod` | resto da divisão decimal |
| `hipotenusa(x, y)` | `hypot` | raiz de x² + y² |
| `copiar_sinal(x, y)` | `copysign` | x com o sinal de y |
| `eh_nan(x)` | `isnan` | é "não-número"? |
| `eh_infinito(x)` | `isinf` | é infinito? |
| `eh_finito(x)` | `isfinite` | é finito? |

Constantes (também exigem `matematica`): `PI` (`M_PI`) e `E` (`M_E`).

```
inclua matematica

inicio() {
    duplo raio = 5.0
    duplo area = PI * potencia(raio, 2.0)
    escreva("area = ", area, "\n")
}
```

---

## 6. Biblioteca `texto`

Exige `inclua texto`.

| PortugolTipado | C | Descrição |
|---|---|---|
| `tamanho(s)` | `strlen` | tamanho |
| `copie(destino, fonte)` | `strcpy` | cópia |
| `junte(destino, fonte)` | `strcat` | concatena |
| `compare(a, b)` | `strcmp` | compara (0 = iguais) |

`==` e `!=` também comparam textos pelo conteúdo (secção 10).

---

## 7. Funções automáticas (`stdlib` e `stdio`)

Não precisam de `inclua`.

### Conversão e aleatórios

| PortugolTipado | C | Descrição |
|---|---|---|
| `absoluto_int(x)` | `abs` | valor absoluto inteiro |
| `converta_inteiro(s)` | `atoi` | texto para inteiro |
| `converta_decimal(s)` | `atof` | texto para decimal |
| `converta_longo(s)` | `atol` | texto para inteiro longo |
| `aleatorio()` | `rand` | número aleatório |
| `semente(n)` | `srand` | define a semente |

### Memória (avançado)

| PortugolTipado | C |
|---|---|
| `aloque(tamanho)` | `malloc` |
| `aloque_zerado(qtd, tamanho)` | `calloc` |
| `realoque(ponteiro, tamanho)` | `realloc` |
| `libere(ponteiro)` | `free` |

### Processo

| PortugolTipado | C |
|---|---|
| `sair(codigo)` | `exit` |
| `aborte()` | `abort` |
| `variavel_ambiente(nome)` | `getenv` |
| `execute(comando)` | `system` |

### Busca e ordenação

| PortugolTipado | C |
|---|---|
| `ordene(array, qtd, tamanho, comparador)` | `qsort` |
| `busque(chave, array, qtd, tamanho, comparador)` | `bsearch` |

### Entrada e saída

| PortugolTipado | C | Descrição |
|---|---|---|
| `leia_caractere()` | `getchar` | lê um caractere |
| `escreva_caractere(c)` | `putchar` | escreve um caractere |
| `escreva_linha(texto)` | `puts` | escreve com quebra de linha |
| `leia_linha(variavel)` | `fgets` | lê uma linha de texto |

---

## 8. Biblioteca `caracteres`

Exige `inclua caracteres`. Recebem um `caractere`.

| PortugolTipado | C | Descrição |
|---|---|---|
| `eh_letra(c)` | `isalpha` | é letra? |
| `eh_numero(c)` | `isdigit` | é dígito? |
| `eh_letra_ou_numero(c)` | `isalnum` | letra ou dígito? |
| `eh_espaco(c)` | `isspace` | espaço, tab ou quebra? |
| `eh_maiuscula(c)` | `isupper` | maiúscula? |
| `eh_minuscula(c)` | `islower` | minúscula? |
| `eh_pontuacao(c)` | `ispunct` | pontuação? |
| `eh_controle(c)` | `iscntrl` | caractere de controlo? |
| `eh_imprimivel(c)` | `isprint` | visível? |
| `eh_grafico(c)` | `isgraph` | visível e não espaço? |
| `eh_hexadecimal(c)` | `isxdigit` | dígito hexadecimal? |
| `eh_branco(c)` | `isblank` | espaço ou tab? |
| `maiusculo(c)` | `toupper` | converte para maiúscula |
| `minusculo(c)` | `tolower` | converte para minúscula |

---

## 9. Biblioteca `tempo`

Exige `inclua tempo`. O tipo `tempo` guarda um instante (`time_t`).

| PortugolTipado | C | Descrição |
|---|---|---|
| `relogio()` | `clock` | ciclos de processador desde o início |
| `diferenca_tempo(fim, inicio)` | `difftime` | diferença em segundos |
| `data_texto(t)` | `ctime` | tempo em texto legível |

---

## 10. Operadores

| Grupo | Operadores |
|---|---|
| Aritméticos | `+  -  *  /  %` |
| Atribuição | `=  +=  -=  *=  /=  %=  ++  --` |
| Comparação | `==  !=  >  <  >=  <=` |
| Lógicos | `&&  \|\|  !` |
| Unário | `-` (negativo) e `!` |

- `inteiro / inteiro` trunca; com um decimal o resultado é decimal.
- `%` só vale para inteiros. Para decimais usa `resto()`.
- `==` e `!=` comparam **textos pelo conteúdo**.
- Os símbolos `&` e `|` sozinhos não existem (não há ponteiros visíveis).
- Precedência, da menor para a maior: `||`, `&&`, `==  !=`, `<  >  <=  >=`, `+  -`, `*  /  %`, unários.

---

## 11. Condicionais e escolha

```
se (idade >= 18) {
    escreva("maior\n")
} senao se (idade >= 13) {
    escreva("adolescente\n")
} senao {
    escreva("crianca\n")
}
```

Os parênteses na condição são obrigatórios.

### `escolha`

```
escolha (opcao) {
    caso 1:
        escreva("um\n")
        pare
    caso 2:
        escreva("dois\n")
        pare
    casocontrario:
        escreva("outro\n")
}
```

`escolha` também funciona sobre `texto` (é traduzido para comparações de texto, porque o `switch` do C não aceita texto).

---

## 12. Ciclos

### `enquanto`

```
enquanto (contador < 5) {
    contador++
}
```

### `faca ... enquanto`

Executa pelo menos uma vez.

```
faca {
    escreva("Idade (18 ou mais): ")
    leia(idade)
} enquanto (idade < 18)
```

### `para`

As tres partes ficam explícitas. O incremento aceita `i = i + 1`, `i++` ou `i--`.

```
para (inteiro i = 0; i < 10; i++) {
    escreva("i = ", i, "\n")
}
```

### `para cada`

Percorre os valores de um array, sem controlar o índice.

```
para cada (inteiro n em numeros) {
    escreva("n = ", n, "\n")
}
```

### `pare` e `continue`

- `pare`: sai do ciclo (ou do `caso`) de vez.
- `continue`: salta só o resto da volta atual.

---

## 13. Funções

```
funcao somar(inteiro a, inteiro b): inteiro {
    retorne a + b
}

funcao saudar(): vazio {
    escreva("Ola!\n")
}
```

- O nome vem logo depois de `funcao`; o tipo de retorno vem no fim, depois de `:`.
- As funções podem ser declaradas em qualquer ordem.
- `retorne` sem valor é aceite antes de `}`.

### Parâmetro por referência (`altere`)

Por padrão o parâmetro é uma cópia. Com `altere`, a função muda a variável original. Nunca se escreve `*` nem `&`.

```
funcao dobrar(altere inteiro x): vazio {
    x = x * 2
}

inteiro numero = 10
dobrar(numero)
```

As formas antigas `altera` e `alterar` ainda funcionam, mas o editor avisa: `obsoleto: use 'altere'`.

### Parâmetro `const`

```
funcao dobro(const inteiro x): inteiro {
    retorne x * 2
}
```

`const` e `altere` não podem estar juntos no mesmo parâmetro: `'const' e 'alterar' não podem ser usados juntos no mesmo parâmetro`.

### Funções externas

Uma declaração **sem corpo** (sem `{}`) descreve uma função que ja existe numa biblioteca C trazida por `inclua`. Não gera protótipo nem implementação no C: a função ja existe no cabeçalho real.

**Sem apelido**: só regista o tipo. A chamada usa o nome real.

```
funcao SDL_Init(inteiro flags): inteiro
```

**Com apelido**: dá um nome curto, ou em português, a função externa. O nome real fica depois do `=`.

```
funcao <apelido>(<tipo> <param>, ...): <tipo_retorno> = <NomeRealDaLib>
```

Exemplo:

```
inclua SDL2/SDL

funcao SDL_inicie(inteiro flags): inteiro = SDL_Init
funcao SDL_crie_janela(texto titulo, inteiro x, inteiro y, inteiro w, inteiro h, inteiro flags): inteiro = SDL_CreateWindow
funcao SDL_destrua_janela(inteiro janela): vazio = SDL_DestroyWindow

inicio() {
    SDL_inicie(32)
    inteiro janela = SDL_crie_janela("Meu Jogo", 100, 100, 800, 600, 4)
    SDL_destrua_janela(janela)
}
```

Gera:

```c
#include <SDL2/SDL.h>

int main() {
    SDL_Init(32);
    int janela = SDL_CreateWindow("Meu Jogo", 100, 100, 800, 600, 4);
    SDL_DestroyWindow(janela);
    return 0;
}
```

Regras:

- O nome real (à direita do `=`) tem de ser **exatamente** igual ao da biblioteca, com as mesmas maiúsculas e minúsculas. O PortugolTipado não traduz nem adivinha. Se errares, o erro vem do linker do C, não do PortugolTipado.
- Não há apelido automático: é um apelido manual por cada função que queiras usar.
- O apelido pode ser qualquer nome de identificador válido, com ou sem o prefixo da biblioteca, em português ou não.
- Os mesmos apelidos servem nos ficheiros `.declare.port` (secção 4).

---

## 13.1. Contratos (`exige` e `garante`)

```
funcao dividir(inteiro a, inteiro b): inteiro
    exige b != 0
{
    retorne a / b
}

funcao limitar(inteiro nota): inteiro
    garante resultado >= 0 && resultado <= 20
{
    se (nota < 0) { retorne 0 }
    se (nota > 20) { retorne 20 }
    retorne nota
}
```

- `exige`: quem chama tem de provar a condição, com um valor fixo ou um `se`.
- `garante`: todos os `retorne` têm de a cumprir. `resultado` é o valor devolvido.
- O que não se consegue provar é erro. Nada é verificado ao correr.

O que o validador sabe provar: `inteiro` comparado com valores fixos (`&&`, `||`, `!`), e contas com `+`, `-` e `*` sobre valores com limites conhecidos. Se a conta puder estourar o `inteiro`, recusa.

Ainda não prova: comparações entre duas variáveis, o que um ciclo calcula, arrays e outros tipos.

---

## 14. Arrays

```
inteiro[] numeros = {1, 2, 3, 4, 5}
inteiro turma[5]
```

O índice começa em `0`.

`texto nomes[50]` são 50 textos, não um texto de 50 letras.

`escreva` não aceita um array inteiro:

```portugol
texto nomes[2] = {"Ana", "Rui"}
escreva(nomes)          // erro
escreva(nomes[0], "\n")  // certo
para cada (texto n em nomes) {
    escreva(n, "\n")     // certo
}
```

### Duas dimensões

```
inteiro[][] matriz = {{1, 2}, {3, 4}}
inteiro grade[2][2]
escreva("valor = ", matriz[1][0], "\n")
```

O tamanho pode vir do literal. A matriz literal tem de ser retangular.

---

## 15. Estruturas

```
estrutura Pessoa {
    texto nome
    inteiro idade
    inteiro notas[10]
}

estrutura Pessoa p1 = {"Ana", 25}
escreva(p1.nome, " tem ", p1.idade, " anos\n")
```

- Campos com tamanho fixo: `inteiro notas[10]`.
- Array de estruturas: `estrutura Pessoa[] turma`.
- Acesso a campo com `.`.

---

## 16. Gráficos (`inclua graficos`)

Janela, desenho, teclado e rato. Funciona no Preview do app e no programa compilado (SDL2).

```
inclua graficos

funcao inicio() {
    abra_janela("Teste", 800, 600)

    enquanto (!tecla_pressionada(TECLA_ESC)) {
        defina_cor(30, 30, 40)
        limpe()

        defina_cor(255, 100, 100)
        preencha_retangulo(400, 300, 50, 50)

        renderize()
        aguarde(16)
    }

    feche_janela()
}
```

| Grupo | Funções |
|---|---|
| Janela | `abra_janela(titulo, largura, altura)`, `feche_janela()`, `defina_titulo_janela(titulo)`, `janela_aberta()`, `largura_janela()`, `altura_janela()`, `largura_tela()`, `altura_tela()` |
| Desenho | `defina_cor(r, g, b)`, `limpe()`, `desenhe_ponto(x, y)`, `desenhe_linha(x1, y1, x2, y2)`, `desenhe_retangulo(x, y, l, a)`, `preencha_retangulo(x, y, l, a)`, `desenhe_elipse(x, y, l, a)`, `preencha_elipse(x, y, l, a)`, `renderize()` |
| Texto | `defina_tamanho_texto(tamanho)`, `desenhe_texto(x, y, conteudo)`, `largura_texto(conteudo)`, `altura_texto(conteudo)` |
| Entrada | `tecla_pressionada(tecla)`, `mouse_x()`, `mouse_y()`, `botao_mouse_pressionado(botao)`, `oculte_cursor()`, `exiba_cursor()` |
| Tempo | `aguarde(ms)`, `tempo_decorrido()` |

Regras:

- A origem `(0, 0)` é o canto superior esquerdo; `y` cresce para baixo.
- Nada aparece antes de `renderize()`.
- Canais de cor fora de 0 a 255 são limitados, sem erro.
- `tecla_pressionada` e `botao_mouse_pressionado` devolvem `logico`. Botões: 1 esquerdo, 2 meio, 3 direito.
- Constantes de tecla: `TECLA_ENTER` (13), `TECLA_ESC` (27), `TECLA_ESPACO` (32), `TECLA_SETA_ESQUERDA` (37), `TECLA_SETA_ACIMA` (38), `TECLA_SETA_DIREITA` (39), `TECLA_SETA_ABAIXO` (40), `TECLA_A` a `TECLA_Z`, `TECLA_0` a `TECLA_9`.
- Não se pode declarar uma função com nome de função da biblioteca gráfica.
- Número errado de argumentos: `'desenhe_linha' espera 4 argumento(s), mas recebeu 3`.
- No Preview, o programa é interrompido com um aviso após 2 000 000 passos seguidos sem `renderize()` nem `aguarde()`.
- O texto na janela só aparece no Preview por enquanto.
- No C gerado, as funções levam o prefixo `tc_` e as constantes `TC_`.
- Compilar: `gcc programa.c graficos.c -o programa $(sdl2-config --cflags --libs) -lm`.

Guia completo: `BibliotecaGrafico-Doc.md`.

---

## 17. Portugol clássico (`.por`)

Programas do Portugol Studio correm como estão. O ficheiro é tratado como clássico quando é `.por` ou começa (depois de espaços e comentários) por `programa {`.

```
programa {
    funcao inicio() {
        real nota

        faca {
            escreva("Digite a nota (0 a 10): ")
            leia(nota)
        } enquanto (nota < 0.0 ou nota > 10.0)

        escreva("Nota registrada: ", nota)
    }
}
```

| Portugol clássico | PortugolTipado |
|---|---|
| `programa { ... }` a envolver tudo | não existe |
| `cadeia` | `texto` |
| `caracter` | `caractere` |
| `e`, `ou`, `nao` | `&&`, `\|\|`, `!` |
| `caso contrario:` | `casocontrario:` |

No editor, estas formas clássicas aparecem com aviso amarelo (`Portugol clássico: use '...'`), mas funcionam.

Ainda não aceito no modo clássico:

- tipo de retorno antes do nome (`funcao inteiro soma(...)`); usa `funcao soma(...): inteiro`;
- variáveis globais;
- `&` para passar por referência (usa `altere`);
- `inclua biblioteca X --> apelido`.

---

## 18. Comentários

```
// uma linha

/*
   varias
   linhas
*/
```

---

## 19. Erros e avisos

### Regras de segurança (antes de gerar o C)

| Situação | Mensagem |
|---|---|
| Ler uma variável sem valor em algum caminho (menos `texto`, arrays e estruturas) | `'x' foi usado sem ter valor` |
| Divisor fixo igual a zero | `divisão por zero` |
| `libere` duas vezes | `'t' já foi libertado com 'libere'` |
| `exige` sem prova | `'dividir' exige uma condição que não está provada aqui` |

Quando o divisor inteiro só se conhece ao correr, o C verifica-o e para com `Linha N: divisão por zero.`

### Formato do erro

```
Erro: linha 5
inteiro x =

mensagem do erro

Sugestão: ...
```

A linha com o código e a mensagem aparecem sempre; a sugestão só quando existe. O nome do ficheiro não entra no texto.

### Vários erros de uma vez

A análise de sintaxe não para no primeiro erro: regista cada construção com erro, salta-a e continua. O programa só é validado e executado quando não há erros de sintaxe.

### Erros de validação comuns

| Situação | Mensagem |
|---|---|
| Variável não declarada | `variável 'x' usada mas não foi declarada` |
| Função não declarada | `função 'f' usada mas não foi declarada` |
| Falta o `inclua` | `'raiz' é da biblioteca 'matematica': falta 'inclua matematica' no início do ficheiro` |
| Tipo incompatível num literal | `tipo incompatível: não é possível atribuir um valor do tipo 'TEXTO' a uma variável do tipo 'INTEIRO'` |
| Função gráfica redeclarada | `'desenhe_linha' já é uma função da biblioteca gráfica (inclua graficos) e não pode ser redeclarada` |

### Avisos ao vivo no editor

O editor marca palavras enquanto escreves, sem compilar:

| Cor | Significado |
|---|---|
| Amarelo | a palavra ainda funciona, mas há forma preferida (`alterar` -> `altere`) |
| Vermelho | não compila |

Dentro de textos, caracteres e comentários nada é marcado.

## Arrays como parâmetro

Escreve `v[]` no parâmetro. O tamanho segue sozinho e cada índice é verificado. `tamanho_de(v)` devolve o número de elementos.

```portugol
funcao somar(inteiro v[]): inteiro {
    inteiro soma = 0
    para (inteiro i = 0; i < tamanho_de(v); i++) {
        soma += v[i]
    }
    retorne soma
}
```

Um array `const` só entra num parâmetro `const`. Não se usa `altere` (o array já pode ser alterado), e matrizes e retorno de arrays ainda não são permitidos.

## Enumerações

```portugol
enumere Estado { ABERTO, PAGO, CANCELADO }
```

- O `escolha` sobre uma enumeração trata todos os valores, ou tem `casocontrario`.
- Só se compara com `==` e `!=`, e só com valores da mesma enumeração.
- Uma variável precisa de valor inicial. Não se usa em contas, `escreva`, arrays nem campos de estrutura.

## Valor obrigatório

- Todo o array precisa de valor. `inteiro v[3] = {0}` começa a zeros.
- Um `texto` tem de ter valor em todos os caminhos antes de ser lido.
- Numa estrutura sem valor, cada campo é preenchido antes de ser lido.
- Não se usa `leia`, `copie` nem `junte` diretamente num campo ou elemento `texto`: lê para uma variável e atribui depois.

## conserve

Mantém o valor entre chamadas (`static` no C). Só número, caractere, lógico ou enumeração, com valor inicial fixo.

```portugol
funcao proximo(): inteiro {
    conserve inteiro n = 0
    n++
    retorne n
}
```

## Operadores de bits

`&`, `|`, `^`, `~`, `<<`, `>>`, só com `inteiro`. O validador exige prova de que o deslocamento fica entre 0 e 31, que o valor não é negativo e que `<<` não estoura. `a & b != 0` significa `(a & b) != 0`.

## Ordem das chamadas

O C não garante a ordem em que calcula as partes de uma instrução. Duas chamadas com efeitos, ou uma chamada que altera uma variável usada na mesma instrução, são recusadas.

```portugol
inteiro a = proximo()
inteiro b = proximo()
escreva(a, " ", b, "\n")
```

## Textos locais

Um `texto` local (sem valor, ou preenchido com `leia`, `copie` ou `junte`) deixa de existir no fim do bloco. Não pode ser devolvido com `retorne`, nem guardado em algo que viva mais tempo.

## Contas que estouram

Em `+ - * / %`, `+=`, `++` e `--` com inteiros, quando o validador não prova que o resultado cabe, o C verifica em execução e pára com a linha do erro. O interpretador ainda não faz esta verificação.


## Arrays com aloque

```portugol
inteiro v[] = aloque(n)
v[0] = 10
libere(v)
```

O array começa a zeros, o C guarda o tamanho e verifica cada índice. Só números, caracteres e lógicos. Não se copia para outro nome nem se devolve, e só se liberta onde foi criado.

## octeto

Número de 0 a 255 (`uint8_t`). Só recebe outro `octeto` ou um número fixo de 0 a 255. `octeto_de(x)` converte e pára se não couber; `corte(x)` fica só com os 8 bits de baixo.

## Contas que dão a volta

`some_em_volta(a, b)`, `subtraia_em_volta(a, b)` e `multiplique_em_volta(a, b)` calculam em 32 bits sem sinal e não param no estouro. Só aceitam `inteiro positivo`, `octeto` ou números.

Os operadores de bits também aceitam `inteiro positivo` e `octeto`. Nestes, `<<` deixa cair os bits que saem. Não se misturam valores com e sem sinal em `&`, `|` e `^`.

## Hexadecimal e operadores compostos

`0xEDB88320`, até 32 bits. Acima de `0x7FFFFFFF` conta como sem sinal e não cabe num `inteiro`. Há `&=`, `|=`, `^=`, `<<=` e `>>=`, com as mesmas regras dos operadores simples.

## Ficheiros binários

Trabalham com arrays de `octeto`.

| Função | Devolve |
|---|---|
| `tamanho_do_ficheiro(nome)` | tamanho em octetos, ou `-1` se falhar |
| `leia_ficheiro(nome, dados)` | octetos lidos (até ao tamanho do array), ou `-1` |
| `grave_ficheiro(nome, dados, quantos)` | `verdadeiro` se gravou |

```portugol
funcao inicio() {
    octeto ola[3] = {111, 108, 97}
    se (!grave_ficheiro("ola.txt", ola, 3)) {
        escreva("não consegui gravar\n")
        retorne
    }

    inteiro n = tamanho_do_ficheiro("ola.txt")
    se (n <= 0) {
        retorne
    }
    octeto dados[] = aloque(n)
    adie libere(dados)
    inteiro lidos = leia_ficheiro("ola.txt", dados)
    escreva("lidos: ", lidos, "\n")     // lidos: 3
}
```

### Gravação segura

`grave_ficheiro` escreve primeiro em `nome.tc_tmp` e só no fim troca pelo original. Se o programa parar ou o disco encher a meio, o ficheiro antigo fica inteiro. Pedir mais octetos do que o array tem pára o programa. No Windows a troca apaga o antigo antes de renomear, por isso não é totalmente atómica.

## adie

`adie libere(v)` faz a chamada ao sair do bloco: no fim, no `retorne`, no `pare` e no `continue`. Vários `adie` correm do último para o primeiro. Só aceita uma chamada a uma função, com nomes ou valores fixos, e os nomes são lidos à saída.

## implemente

```portugol
implemente Soma {
    funcao junte(octeto d): vazio {
        eu.a = eu.a + d
    }
}
// s.junte(x) no C é Soma_junte(&s, x)
```

`eu` é a própria estrutura e pode ser alterada.

## oculte

`oculte funcao` só é vista pelo próprio ficheiro (`static` no C). Também serve dentro de `implemente`.

## Fatias

`some(dados[2..6])` passa as posições 2 a 5, sem copiar. O C verifica os limites. Só serve para um parâmetro array de uma função tua, e os limites são nomes, números ou contas simples.

## Tabelas constantes

`const inteiro BASE[] = {3, 4, 5}`, fora das funções. No C é `static const`. Só números, caracteres e lógicos com valor fixo. Só se passa a um parâmetro `const`.

## Erros como valor

Uma função `falivel` pode falhar, e quem a chama é obrigado a usar `tente`.

```portugol
funcao divida(inteiro a, inteiro b): inteiro falivel {
    se (b == 0) {
        falhe "divisão por zero"
    }
    retorne a / b
}

funcao inicio() {
    inteiro r = tente divida(10, 0) senao (erro) {
        escreva(erro, "\n")
        retorne
    }
    escreva(r, "\n")
}
```

- O bloco do `senao` de uma variável nova tem de sair (`retorne`, `falhe`, `pare` ou `continue`), para a variável nunca ficar sem valor.
- Dentro de outra função `falivel`, `tente` sem `senao` passa o erro a quem a chamou.
- Numa função `vazio falivel`, a chamada escreve-se numa linha sozinha: `tente grave() senao (erro) { ... }`.
- `falhe` leva um texto fixo ou o erro recebido no `senao`.
- Só devolve número, caractere, lógico ou `vazio`, e ainda não aceita `garante`.

No C, a função devolve `NULL` ou o texto do erro, e o resultado sai por ponteiro.

## Retorno obrigatório

Uma função com retorno tem de acabar em `retorne` em todos os caminhos (ou `falhe`, se for `falivel`). Contam também um `se` com `senao` em que todos os ramos saem, um `escolha` completo e um ciclo sem fim e sem `pare`.

## lista

Array que cresce sozinho. Começa vazia e acrescenta-se com `acrescente`. Guarda números, caracteres, lógicos ou estruturas. Cada índice é verificado em execução.

```portugol
funcao inicio() {
    lista inteiro notas
    adie libere(notas)
    notas.acrescente(15)
    notas.acrescente(18)
    para cada (inteiro n em notas) {
        escreva(n, "\n")
    }
    escreva("total: ", tamanho_de(notas), "\n")
}
```

Saída: `15`, `18`, `total: 2`.

### Lista de estruturas

```portugol
estrutura Aluno {
    texto nome
    inteiro nota
}

funcao inicio() {
    lista Aluno turma
    adie libere(turma)

    Aluno a = {"Ana", 17}
    turma.acrescente(a)             // entra uma cópia
    turma.acrescente({"Rui", 12})   // ou escrita no próprio sítio

    a.nota = 0                      // não muda o que está na lista
    para cada (Aluno x em turma) {
        escreva(x.nome, ": ", x.nota, "\n")
    }
}
```

Saída:

```
Ana: 17
Rui: 12
```

Os textos dos campos não são copiados, só apontados. Um texto local de um bloco interior não pode entrar numa lista de fora:

```portugol
se (verdadeiro) {
    texto n
    leia(n)
    turma.acrescente({n, 10})   // erro: 'turma' vive mais tempo do que o texto
}
```

### Passar a uma função

Para a função poder acrescentar, recebe a lista com `altere lista`:

```portugol
funcao junte_um(altere lista inteiro v, inteiro x): vazio {
    v.acrescente(x)
}
```

A mesma lista não pode ir noutro argumento dessa chamada, e só quem a criou a liberta.

## Intervalos

`para cada (inteiro i em 0..n)` percorre de 0 a n-1. O fim é calculado uma só vez.

## Converter texto em número

`interprete_inteiro(t)` e `interprete_decimal(t)` são `falivel`: chamam-se sempre com `tente`, e um texto inválido é um erro, não um zero.

```portugol
funcao inicio() {
    texto t
    escreva("Idade: ")
    leia(t)
    inteiro idade = tente interprete_inteiro(t) senao (erro) {
        escreva(erro, "\n")
        retorne
    }
    escreva("Para o ano: ", idade + 1, "\n")
}
```

| Entrada | Resultado |
|---|---|
| `" 42 "` | `42` |
| `"abc"` ou `"12x"` | erro: `o texto não é um número inteiro` |
| `"99999999999"` | erro: `o número não cabe num inteiro` |

`interprete_decimal` devolve `duplo` e usa ponto: `"2.5"`.

`converta_inteiro` e `converta_decimal` continuam a existir para programas antigos, mas devolvem `0` em silêncio quando o texto é inválido. Em código novo usa `interprete_`.

## Texto UTF-8

Um `texto` é uma sequência de octetos, e letras como `ç` e `ã` ocupam dois.

| Função | Devolve |
|---|---|
| `conte_caracteres(t)` | número de caracteres (pontos de código) |
| `utf8_valido(t)` | `falso` se os octetos não forem UTF-8 válido |

```portugol
funcao inicio() {
    texto palavra = "ação"
    se (utf8_valido(palavra)) {
        escreva(conte_caracteres(palavra), "\n")   // 4
    }
}
```

`tamanho(palavra)`, da biblioteca `texto`, conta octetos e dá `6`. Um acento escrito como marca separada conta como mais um caractere.

## teste

```portugol
teste "dobre funciona" {
    confirme(dobre(4) == 8)
}
```

Os testes correm antes do `inicio`. Um `confirme` falso mostra o nome do teste e a linha, e o programa pára. Para os retirar, compila o C com `-DSEM_TESTES`.
