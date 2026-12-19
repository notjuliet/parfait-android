package social.parfait.kit

import java.util.regex.MatchResult
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Code in a post's code block, coloured as most editors colour it: keywords, strings, numbers and constants,
 * function names, types, properties, comments and punctuation, for the languages people post most and the
 * other common ones. Not a parser: one pass of patterns per language, then a word's kind from what's around it.
 * The web app's own (its lib/highlight.ts), rule for rule.
 */
object Highlight {
    enum class Kind {
        COMMENT, KEYWORD, STRING, NUMBER, FUNCTION, TYPE, PROPERTY, PUNCTUATION, ADDED, REMOVED;

        val rawValue: String get() = name.lowercase()
    }

    data class Token(val text: String, val kind: Kind?)

    private object Comments {
        const val SLASH = """\/\/[^\n]*|\/\*[\s\S]*?(?:\*\/|$)"""
        const val LINE = """\/\/[^\n]*"""
        const val BLOCK = """\/\*[\s\S]*?(?:\*\/|$)"""
        const val HASH = """#[^\n]*"""
        const val DASH = """--[^\n]*"""
    }

    private object Strings {
        const val DOUBLE = """"(?:\\.|[^"\\\n])*"?"""
        const val SINGLE = """'(?:\\.|[^'\\\n])*'?"""

        /** A character, as Rust and C write one: not a lifetime ('a), which doesn't close. */
        const val CHAR = """'(?:\\.|[^'\\\n])'"""
        const val BACK = """`(?:\\.|[^`\\])*`?"""
        const val TRIPLE = """""${'"'}[\s\S]*?(?:""${'"'}|$)|'''[\s\S]*?(?:'''|$)"""
    }

    private const val NUMBER = """\b(?:0x[\da-fA-F_]+|0b[01_]+|\d[\d_]*(?:\.\d[\d_]*)?(?:[eE][+-]?\d+)?)[a-zA-Z%]*"""

    /** Operators and brackets: there, but quiet. */
    private const val PUNCTUATION = """[{}()[\];,.<>=+\-*/%!&|^~?:]+"""

    private class Language(
        val comments: List<String>,
        val strings: List<String>,
        /** Its keywords. */
        val words: String,
        /** Things only some languages have, by the kind they're coloured as, in the web's order. */
        val marks: List<Pair<Kind, List<String>>> = emptyList(),
        /** Keywords in any case, as SQL's. */
        val anyCase: Boolean = false,
        /** A string before a colon is a key, as JSON's and YAML's are. */
        val keys: Boolean = false,
    )

    /** Values every language names: coloured as numbers are. */
    private val constants = "true false null nil None True False Nil undefined NaN Infinity iota self Self this".split(" ").toSet()

    private const val C_LIKE = "break case const continue default do else enum for if return static struct switch while"
    private const val JS =
        "$C_LIKE as async await catch class debugger delete export extends finally from function get implements import in instanceof interface let new of private protected public readonly satisfies set super throw try type typeof var void yield keyof declare namespace abstract"

    private val languages: Map<String, Language> = mapOf(
        "js" to Language(listOf(Comments.SLASH), listOf(Strings.DOUBLE, Strings.SINGLE, Strings.BACK), JS, listOf(Kind.FUNCTION to listOf("""@\w+"""))),
        "rust" to Language(
            listOf(Comments.SLASH), listOf(Strings.DOUBLE, Strings.CHAR),
            "as async await break const continue crate dyn else enum extern fn for if impl in let loop match mod move mut pub ref return static struct super trait type unsafe use where while",
            // Macros (println!) and lifetimes ('a), and attributes (#[derive]).
            listOf(
                Kind.FUNCTION to listOf("""\b\w+!(?=\s*[(\[{])"""),
                Kind.TYPE to listOf("""'[a-z_]\w*\b(?!')"""),
                Kind.KEYWORD to listOf("""#!?\[[^\]\n]*\]"""),
            ),
        ),
        "go" to Language(
            listOf(Comments.SLASH), listOf(Strings.DOUBLE, Strings.CHAR, Strings.BACK),
            "break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var",
        ),
        "gleam" to Language(
            listOf(Comments.LINE), listOf(Strings.DOUBLE), "as assert case const echo else fn if import let opaque panic pub todo type use",
            listOf(Kind.FUNCTION to listOf("""@\w+""")),
        ),
        "python" to Language(
            listOf(Comments.HASH), listOf(Strings.TRIPLE, Strings.DOUBLE, Strings.SINGLE),
            "and as assert async await break case class continue def del elif else except finally for from global if import in is lambda match nonlocal not or pass raise return try while with yield",
            listOf(Kind.FUNCTION to listOf("""@[\w.]+""")),
        ),
        "ruby" to Language(
            listOf(Comments.HASH), listOf(Strings.DOUBLE, Strings.SINGLE),
            "alias and begin break case class def do else elsif end ensure for if in module next not or redo require rescue retry return super then unless until when while yield",
            listOf(Kind.NUMBER to listOf(""":\w+"""), Kind.PROPERTY to listOf("""@{1,2}\w+""")),
        ),
        "shell" to Language(
            listOf(Comments.HASH), listOf(Strings.DOUBLE, Strings.SINGLE),
            "if then else elif fi for while until do done case esac in function return local export exit set unset source alias sudo cd echo",
            listOf(Kind.PROPERTY to listOf("""\${'$'}\{?[\w@#?*!-]+\}?""")),
        ),
        "sql" to Language(
            listOf(Comments.DASH, Comments.BLOCK), listOf(Strings.SINGLE, Strings.DOUBLE),
            "select from where insert into values update set delete create table index view drop alter add column join left right inner outer full on as and or not is in like between order by group having limit offset distinct union all primary key foreign references default returning with case when then else end begin commit",
            anyCase = true,
        ),
        "c" to Language(
            listOf(Comments.SLASH), listOf(Strings.DOUBLE, Strings.CHAR),
            "$C_LIKE auto char double extern float goto inline int long register short signed sizeof typedef union unsigned void volatile bool nullptr class namespace template typename private protected public virtual override new delete using",
            listOf(Kind.KEYWORD to listOf("""#\s*\w+""")),
        ),
        "java" to Language(
            listOf(Comments.SLASH), listOf(Strings.TRIPLE, Strings.DOUBLE, Strings.CHAR),
            "$C_LIKE abstract boolean byte catch char class double extends final finally float implements import instanceof int interface long new package private protected public short super synchronized throw throws try var void val fun when object data sealed override open lateinit companion is in out suspend",
            listOf(Kind.FUNCTION to listOf("""@\w+""")),
        ),
        "swift" to Language(
            listOf(Comments.SLASH), listOf(Strings.TRIPLE, Strings.DOUBLE),
            "$C_LIKE actor any as associatedtype async await catch class defer deinit extension fileprivate func guard import in init inout internal is let open private protocol public repeat rethrows some super throw throws try typealias var where",
            listOf(Kind.FUNCTION to listOf("""@\w+""")),
        ),
        "php" to Language(
            listOf(Comments.SLASH, Comments.HASH), listOf(Strings.DOUBLE, Strings.SINGLE),
            "$C_LIKE abstract and array as catch class clone echo elseif extends final finally fn foreach function global implements include instanceof interface isset match namespace new or print private protected public require throw trait try unset use var yield",
            listOf(Kind.PROPERTY to listOf("""\${'$'}\w+""")),
        ),
        "lua" to Language(
            listOf("""--\[\[[\s\S]*?(?:\]\]|$)""", Comments.DASH), listOf(Strings.DOUBLE, Strings.SINGLE),
            "and break do else elseif end for function goto if in local not or repeat return then until while",
        ),
        "zig" to Language(
            listOf(Comments.LINE), listOf(Strings.DOUBLE, Strings.CHAR),
            "$C_LIKE align and anytype async await catch comptime defer errdefer error export extern fn inline noalias opaque or orelse packed pub resume test threadlocal try union unreachable usingnamespace var volatile",
            listOf(Kind.FUNCTION to listOf("""@\w+""")),
        ),
        "elixir" to Language(
            listOf(Comments.HASH), listOf(Strings.TRIPLE, Strings.DOUBLE),
            "after alias and case catch cond def defmodule defp defstruct do else end fn for if import in not or quote raise receive require rescue try unless use when with",
            listOf(Kind.NUMBER to listOf(""":\w+"""), Kind.PROPERTY to listOf("""@\w+""")),
        ),
        "css" to Language(
            listOf(Comments.BLOCK), listOf(Strings.DOUBLE, Strings.SINGLE), "important inherit initial unset none auto",
            // At-rules, colours, and properties.
            listOf(
                Kind.KEYWORD to listOf("""@[\w-]+"""),
                Kind.NUMBER to listOf("""#[\da-fA-F]{3,8}\b"""),
                Kind.PROPERTY to listOf("""[\w-]+(?=\s*:[^:])""", """--[\w-]+"""),
            ),
        ),
        "json" to Language(listOf(Comments.SLASH), listOf(Strings.DOUBLE), "", keys = true),
        "yaml" to Language(
            listOf(Comments.HASH), listOf(Strings.DOUBLE, Strings.SINGLE), "yes no on off",
            // A key at its line's start, and a TOML table.
            listOf(
                Kind.PROPERTY to listOf("""(?<=^|\n)[ \t-]*[\w.-]+(?=[ \t]*[:=])"""),
                Kind.TYPE to listOf("""(?<=^|\n)\[[^\]\n]*\]"""),
            ),
            keys = true,
        ),
    )

    private val aliases = mapOf(
        "javascript" to "js", "jsx" to "js", "mjs" to "js", "cjs" to "js", "ts" to "js", "typescript" to "js", "tsx" to "js",
        "rs" to "rust", "golang" to "go", "py" to "python", "rb" to "ruby",
        "sh" to "shell", "bash" to "shell", "zsh" to "shell", "fish" to "shell", "console" to "shell",
        "h" to "c", "cpp" to "c", "c++" to "c", "cc" to "c", "hpp" to "c",
        "cs" to "java", "csharp" to "java", "kt" to "java", "kotlin" to "java", "scala" to "java", "dart" to "java",
        "ex" to "elixir", "exs" to "elixir", "scss" to "css", "less" to "css", "jsonc" to "json", "json5" to "json",
        "yml" to "yaml", "toml" to "yaml", "ini" to "yaml",
    )

    /** Most languages, near enough: C's comments, their strings, a mix of their keywords. */
    private val generic = Language(listOf(Comments.SLASH), listOf(Strings.DOUBLE, Strings.SINGLE, Strings.BACK), "$JS fn def func let mut pub impl use match")

    private class Compiled(val pattern: Pattern, val groups: Set<String>, val words: Set<String>, val marks: List<Kind>)

    private val compiled: Map<String, Compiled> by lazy { languages.mapValues { compile(it.value) } + ("" to compile(generic)) }

    private fun compile(language: Language): Compiled {
        val groups = mutableSetOf<String>()
        fun group(name: String, parts: List<String>): String {
            if (parts.isEmpty()) return ""
            groups += name
            return "(?<$name>${parts.joinToString("|")})|"
        }
        val marks = language.marks.joinToString("") { group("mark${it.first.rawValue}", it.second) }
        val source = group("comment", language.comments) + group("string", language.strings) + marks +
            "(?<number>$NUMBER)|(?<word>[A-Za-z_][\\w]*)|(?<punctuation>$PUNCTUATION)"
        groups += listOf("number", "word", "punctuation")
        val words = language.words.split(" ").filter { it.isNotEmpty() }.map { if (language.anyCase) it.lowercase() else it }
        return Compiled(pattern(icu(source)), groups, words.toSet(), language.marks.map { it.first })
    }

    /**
     * A JavaScript pattern as ICU (and Java) reads it the same: `\w` and `\d` only ASCII, as JavaScript's are;
     * `$` the very end, not before a last line break; a `[` or `&` inside brackets only itself, not a set within
     * a set.
     */
    internal fun icu(pattern: String): String {
        val out = StringBuilder()
        var inClass = false
        var at = 0
        while (at < pattern.length) {
            val c = pattern[at++]
            if (c == '\\' && at < pattern.length) {
                when (val next = pattern[at++]) {
                    'w' -> out.append(if (inClass) "a-zA-Z0-9_" else "[a-zA-Z0-9_]")
                    'd' -> out.append(if (inClass) "0-9" else "[0-9]")
                    else -> out.append('\\').append(next)
                }
            } else if (inClass) {
                when (c) {
                    ']' -> { inClass = false; out.append(c) }
                    '[', '&' -> out.append('\\').append(c)
                    else -> out.append(c)
                }
            } else if (c == '[') {
                inClass = true
                out.append(c)
            } else if (c == '$') {
                out.append("\\z")
            } else {
                out.append(c)
            }
        }
        return out.toString()
    }

    private val calledAfter = pattern("^\\s*!?\\s*\\(")
    private val dotBefore = pattern("\\.\\s*$")
    private val shouting = pattern("[A-Z][A-Z0-9_]+")

    /** A word's kind, from itself and what's either side of it. */
    private fun wordKind(word: String, before: String, after: String, words: Set<String>, anyCase: Boolean): Kind? {
        val called = calledAfter.find(after) != null
        // After a dot it's a property or a method, whatever it's called: api.get, node.type.
        if (dotBefore.find(before) != null) return if (called) Kind.FUNCTION else Kind.PROPERTY
        if ((if (anyCase) word.lowercase() else word) in words) return Kind.KEYWORD
        if (word in constants) return Kind.NUMBER
        if (called) return Kind.FUNCTION
        if (shouting.matcher(word).matches()) return Kind.NUMBER
        if (word.firstOrNull() in 'A'..'Z') return Kind.TYPE
        return null
    }

    /** A diff: what's added and what's taken out, by line. */
    private fun diff(code: String): List<Token> {
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (character in Text.graphemes(code)) {
            current.append(character)
            if (character == "\n" || character == "\r\n") {
                lines += current.toString()
                current = StringBuilder()
            }
        }
        if (current.isNotEmpty() || lines.isEmpty()) lines += current.toString()
        return lines.map { line ->
            Token(
                line,
                when {
                    line.startsWith("+") -> Kind.ADDED
                    line.startsWith("-") -> Kind.REMOVED
                    line.startsWith("@@") -> Kind.FUNCTION
                    else -> null
                },
            )
        }
    }

    private val markupPattern by lazy {
        pattern(icu("""(?<comment><!--[\s\S]*?(?:-->|$))|(?<open><\/?)(?<tag>[\w:-]+)|(?<string>"[^"]*"?|'[^']*'?)|(?<property>[\w:-]+(?==))|(?<punctuation>\/?>|=)"""))
    }

    private fun Matcher.took(name: String): Boolean = start(name) != -1

    /** HTML and XML: their tags and attributes, strings and comments. */
    private fun markup(code: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var at = 0
        val matcher = markupPattern.matcher(code)
        while (matcher.find()) {
            if (matcher.start() > at) tokens += Token(code.substring(at, matcher.start()), null)
            if (matcher.took("tag")) {
                tokens += Token(matcher.group("open"), Kind.PUNCTUATION)
                tokens += Token(matcher.group("tag"), Kind.KEYWORD)
            } else {
                val kind = listOf(Kind.COMMENT, Kind.STRING, Kind.PROPERTY, Kind.PUNCTUATION).firstOrNull { matcher.took(it.rawValue) }
                tokens += Token(matcher.group(), kind)
            }
            at = matcher.end()
        }
        if (at < code.length) tokens += Token(code.substring(at), null)
        return tokens
    }

    private val keyAfter = pattern("^\\s*:(?!:)")

    /** Code in tokens, each with its kind if it has one, for the language its block is in. */
    fun tokens(code: String, language: String): List<Token> {
        val name = aliases[language] ?: language
        if (name == "diff" || name == "patch") return diff(code)
        if (name in setOf("html", "xml", "svg", "vue", "svelte")) return markup(code)
        val spec = languages[name] ?: generic
        val compiled = compiled[if (languages[name] == null) "" else name] ?: return listOf(Token(code, null))
        val length = code.length
        fun slice(from: Int, to: Int): String {
            val start = from.coerceIn(0, length)
            val end = to.coerceIn(start, length)
            return code.substring(start, end)
        }
        fun MatchResult.has(group: String) = group in compiled.groups && (this as Matcher).start(group) != -1
        val tokens = mutableListOf<Token>()
        var at = 0
        val matcher = compiled.pattern.matcher(code)
        while (matcher.find()) {
            val start = matcher.start()
            if (start > at) tokens += Token(slice(at, start), null)
            val end = matcher.end()
            val word = matcher.group()
            val mark = compiled.marks.firstOrNull { matcher.has("mark${it.rawValue}") }
            val kind = when {
                matcher.has("comment") -> Kind.COMMENT
                matcher.has("string") -> if (spec.keys && keyAfter.find(slice(end, end + 8)) != null) Kind.PROPERTY else Kind.STRING
                mark != null -> mark
                matcher.has("number") -> Kind.NUMBER
                matcher.has("punctuation") -> Kind.PUNCTUATION
                else -> wordKind(word, slice(start - 4, start), slice(end, end + 4), compiled.words, spec.anyCase)
            }
            tokens += Token(word, kind)
            at = end
        }
        if (at < length) tokens += Token(slice(at, length), null)
        return tokens
    }
}
