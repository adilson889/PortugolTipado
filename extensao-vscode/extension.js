const vscode = require('vscode');
const cp = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');

function transpilar(context, ficheiro, saida) {
    const java = vscode.workspace.getConfiguration('portugol').get('java');
    const args = ['-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
        '-jar', path.join(context.extensionPath, 'port.jar'), '-o', saida, ficheiro];
    return new Promise(resolve => {
        cp.execFile(java, args, { encoding: 'utf8' }, (erro, _, stderr) => {
            if (!erro) return resolve(null);
            resolve(erro.code === 'ENOENT' ? 'Java não encontrado. Instale o Java 17.' : (stderr || erro.message).trim());
        });
    });
}

async function validar(context, documento, erros, saida) {
    if (documento.languageId !== 'portugol' || documento.uri.scheme !== 'file') return false;
    const temporaria = !saida;
    const destino = saida || path.join(os.tmpdir(), `portugol-${process.pid}.c`);
    const falha = await transpilar(context, documento.fileName, destino);
    if (temporaria) fs.rm(destino, { force: true }, () => {});
    erros.delete(documento.uri);
    if (!falha) return true;
    const linha = /Erro: linha (\d+)/.exec(falha);
    const numero = Math.min(Math.max(linha ? Number(linha[1]) - 1 : 0, 0), documento.lineCount - 1);
    const mensagem = linha ? falha.split(/\r?\n\r?\n/).slice(1).join('\n') || falha : falha;
    erros.set(documento.uri, [new vscode.Diagnostic(documento.lineAt(numero).range, mensagem, vscode.DiagnosticSeverity.Error)]);
    return false;
}

async function gerar(context, erros) {
    const documento = vscode.window.activeTextEditor?.document;
    if (!documento || documento.languageId !== 'portugol') return null;
    await documento.save();
    const destino = documento.fileName.replace(/\.port$/, '.c');
    const marca = '/* Gerado pelo PortugolTipado */';
    if (fs.existsSync(destino) && !fs.readFileSync(destino, 'utf8').startsWith(marca)) {
        vscode.window.showErrorMessage(`Já existe um ${path.basename(destino)} que não foi gerado pelo PortugolTipado.`);
        return null;
    }
    if (!await validar(context, documento, erros, destino)) {
        vscode.window.showErrorMessage('O programa tem erros. Veja o painel de problemas.');
        return null;
    }
    fs.writeFileSync(destino, marca + '\n' + fs.readFileSync(destino, 'utf8'));
    return destino;
}

function activate(context) {
    const erros = vscode.languages.createDiagnosticCollection('portugol');
    context.subscriptions.push(
        erros,
        vscode.workspace.onDidSaveTextDocument(d => validar(context, d, erros)),
        vscode.workspace.onDidOpenTextDocument(d => validar(context, d, erros)),
        vscode.commands.registerCommand('portugol.gerarC', async () => {
            const destino = await gerar(context, erros);
            if (destino) vscode.window.showInformationMessage(`Criado: ${path.basename(destino)}`);
        }),
        vscode.commands.registerCommand('portugol.executar', async () => {
            const c = await gerar(context, erros);
            if (!c) return;
            const gcc = vscode.workspace.getConfiguration('portugol').get('gcc');
            const programa = c.replace(/\.c$/, process.platform === 'win32' ? '.exe' : '');
            const tarefa = new vscode.Task({ type: 'portugol' }, vscode.TaskScope.Workspace, 'Executar', 'PortugolTipado',
                new vscode.ProcessExecution(gcc, [c, '-o', programa, '-lm']));
            const fim = vscode.tasks.onDidEndTaskProcess(e => {
                if (e.execution.task !== tarefa && e.execution.task.name !== tarefa.name) return;
                fim.dispose();
                if (e.exitCode !== 0) return;
                const terminal = vscode.window.createTerminal({ name: 'PortugolTipado', shellPath: programa });
                terminal.show();
            });
            await vscode.tasks.executeTask(tarefa);
        })
    );
    vscode.workspace.textDocuments.forEach(d => validar(context, d, erros));
}

module.exports = { activate };
