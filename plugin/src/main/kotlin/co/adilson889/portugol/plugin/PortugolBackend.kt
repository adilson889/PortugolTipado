package co.adilson889.portugol.plugin

import dev.ide.lang.AnalysisResult
import dev.ide.lang.BackendCapability
import dev.ide.lang.CompilationContext
import dev.ide.lang.LanguageBackend
import dev.ide.lang.LanguageId
import dev.ide.lang.SourceAnalyzer
import dev.ide.lang.dom.Diagnostic
import dev.ide.lang.dom.DomNode
import dev.ide.lang.dom.NodeKind
import dev.ide.lang.dom.ParsedFile
import dev.ide.lang.dom.TextRange
import dev.ide.lang.folding.FoldingService
import dev.ide.lang.formatting.FormattingService
import dev.ide.lang.highlight.SemanticHighlightService
import dev.ide.lang.highlight.SemanticToken
import dev.ide.lang.hints.InlayHintService
import dev.ide.lang.imports.ImportOrganizerService
import dev.ide.lang.incremental.DocumentEdit
import dev.ide.lang.incremental.DocumentSnapshot
import dev.ide.lang.incremental.IncrementalParser
import dev.ide.lang.incremental.ReparseResult
import dev.ide.lang.resolve.ResolveResult
import dev.ide.lang.resolve.Scope
import dev.ide.lang.resolve.Symbol
import dev.ide.lang.resolve.SymbolFilter
import dev.ide.lang.resolve.TypeRef
import dev.ide.lang.signature.SignatureHelpService
import dev.ide.vfs.VirtualFile
import java.util.concurrent.ConcurrentHashMap

class PortugolBackend : LanguageBackend {
    override val id = "portugol"
    override val languages = setOf(LanguageId(LINGUAGEM))
    override val capabilities = setOf(BackendCapability.ERROR_RECOVERY)

    override fun createAnalyzer(ctx: CompilationContext): SourceAnalyzer = Analisador()
}

private class Analisador : SourceAnalyzer {
    private val textos = ConcurrentHashMap<String, CharSequence>()

    override val incrementalParser: IncrementalParser = object : IncrementalParser {
        override fun parseFull(snapshot: DocumentSnapshot): ParsedFile {
            textos[snapshot.file.path] = snapshot.text
            return Ficheiro(snapshot.file, snapshot.version, snapshot.text)
        }

        override fun reparse(previous: ParsedFile, newSnapshot: DocumentSnapshot, edits: List<DocumentEdit>): ReparseResult {
            val arvore = parseFull(newSnapshot)
            return ReparseResult(arvore, arvore.range, reusedSubtrees = 0)
        }
    }

    override val semanticHighlighter: SemanticHighlightService = object : SemanticHighlightService {
        override suspend fun highlight(file: VirtualFile): List<SemanticToken> = emptyList()
    }

    override val inlayHints: InlayHintService? = null
    override val signatureHelp: SignatureHelpService? = null
    override val folding: FoldingService? = null
    override val formatting: FormattingService? = null
    override val importOrganizer: ImportOrganizerService? = null

    override suspend fun parsedFile(file: VirtualFile): ParsedFile = Ficheiro(file, 0, textos[file.path] ?: "")
    override suspend fun analyze(file: VirtualFile): AnalysisResult = AnalysisResult(file, emptyList())
    override fun resolve(node: DomNode): ResolveResult = ResolveResult.Unresolved
    override fun scopeAt(file: VirtualFile, offset: Int): Scope = SemEscopo
    override fun expectedTypeAt(file: VirtualFile, offset: Int): TypeRef? = null

    private class Ficheiro(
        override val file: VirtualFile,
        override val documentVersion: Long,
        private val texto: CharSequence,
    ) : ParsedFile {
        override val kind: NodeKind = NodeKind("portugol.file")
        override val range: TextRange = TextRange(0, texto.length)
        override val parent: DomNode? = null
        override val children: List<DomNode> = emptyList()
        override val diagnostics: List<Diagnostic> = emptyList()
        override fun text(): CharSequence = texto
        override fun nodeAt(offset: Int): DomNode = this
        override fun nodesIn(range: TextRange): Sequence<DomNode> = sequenceOf(this)
    }

    private object SemEscopo : Scope {
        override val enclosing: Scope? = null
        override fun symbols(filter: SymbolFilter): List<Symbol> = emptyList()
        override fun resolve(name: String): ResolveResult = ResolveResult.Unresolved
    }
}
