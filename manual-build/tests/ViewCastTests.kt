package id.distrosaja.pos

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Regression test for the v0.14.2 cold-start crash (7 Dec 2026):
 * `findViewById<Button>(R.id.btn_pin_retry)` etc. in showPinLogin threw
 * ClassCastException because v0.14.0 turned those three PIN-login "buttons"
 * into blue text links (<TextView>) while MainActivity still cast them to
 * Button. The crash only fired on a cold start (process recreated ->
 * onCreate -> showPinLogin); a warm resume never re-ran onCreate, so the
 * bad casts never executed.
 *
 * This test statically verifies EVERY findViewById<T>(R.id.x) in the
 * Kotlin sources against the actual XML tag of @+id/x in the layout that
 * call site inflates (all variants). A cast is valid only when the XML
 * runtime class IS the cast type or a subclass of it (Button IS a
 * TextView; a TextView is NOT a Button). It must FAIL on the v0.14.1
 * tree (3 mismatches) and PASS after the fix.
 *
 * Pure JVM: only java.io + javax.xml (JDK). No Android classes.
 *
 * Run (from the project root):
 *   kotlinc -d /tmp/pos-tests manual-build/tests/ViewCastTests.kt
 *   java -cp /tmp/pos-tests:/home/hatch/.local/kotlinc/lib/kotlin-stdlib.jar \
 *     id.distrosaja.pos.ViewCastTestsKt
 * (Or compile it together with LogicTests.kt; it has its own main.)
 */
private var castFailures = 0
private var castChecks = 0

private fun checkCast(name: String, condition: Boolean) {
    castChecks++
    if (condition) {
        println("PASS: $name")
    } else {
        castFailures++
        println("FAIL: $name")
    }
}

// Child -> parent (single-inheritance chain, Android widgets only).
private val castParent = mapOf(
    "Button" to "TextView",
    "EditText" to "TextView",
    "CheckBox" to "CompoundButton",
    "RadioButton" to "CompoundButton",
    "Switch" to "CompoundButton",
    "ToggleButton" to "CompoundButton",
    "CompoundButton" to "Button",
    "ImageButton" to "ImageView",
    "ImageView" to "View",
    "TextView" to "View",
    "Spinner" to "AdapterView",
    "ListView" to "AdapterView",
    "GridView" to "AdapterView",
    "ExpandableGridView" to "GridView",
    "AdapterView" to "ViewGroup",
    "ScrollView" to "FrameLayout",
    "FrameLayout" to "ViewGroup",
    "LinearLayout" to "ViewGroup",
    "RelativeLayout" to "ViewGroup",
    "GridLayout" to "ViewGroup",
    "ViewGroup" to "View"
)

private fun simpleType(raw: String): String = raw.substringAfterLast(".")

private fun isSubclassOrSame(runtime: String, cast: String): Boolean {
    var cur: String? = runtime
    while (cur != null) {
        if (cur == cast) return true
        cur = castParent[cur]
    }
    return false
}

private fun findProjectRoot(): File {
    val override = System.getProperty("pos.project.root")
    if (override != null) return File(override)
    var dir: File? = File(System.getProperty("user.dir")).absoluteFile
    repeat(6) {
        val candidate = File(dir, "app/src/main/res")
        if (candidate.isDirectory) return dir!!
        dir = dir?.parentFile
    }
    throw IllegalStateException("project root not found (no app/src/main/res)")
}

/** layout base name -> id -> set of tags (all variants merged). */
private fun readLayouts(resDir: File): Map<String, Map<String, Set<String>>> {
    val factory = DocumentBuilderFactory.newInstance()
    val out = mutableMapOf<String, MutableMap<String, MutableSet<String>>>()
    resDir.walkTopDown()
        .filter { it.isDirectory && it.name.startsWith("layout") }
        .forEach { dir ->
            dir.listFiles { f -> f.name.endsWith(".xml") }?.forEach { file ->
                val layout = file.nameWithoutExtension
                val doc = factory.newDocumentBuilder().parse(file)
                val nodes = doc.getElementsByTagName("*")
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i)
                    val idAttr = el.attributes?.getNamedItem("android:id")
                        ?.nodeValue ?: continue
                    val id = idAttr.removePrefix("@+id/").removePrefix("@id/")
                    if (!idAttr.startsWith("@") || id.contains("/")) continue
                    val tag = simpleType(el.nodeName)
                    out.getOrPut(layout) { mutableMapOf() }
                        .getOrPut(id) { mutableSetOf() }.add(tag)
                }
            }
        }
    return out
}

/** Holder class constructor params in order (paren-balanced parse, so a
 *  ')' inside a comment cannot truncate the list — the v0.14.1 audit
 *  script's regex version failed on exactly that). */
private fun holderParams(text: String): List<String> {
    val start = text.indexOf("class Holder(")
    if (start < 0) return emptyList()
    var depth = 0
    var i = text.indexOf('(', start)
    val params = StringBuilder()
    while (i < text.length) {
        val c = text[i]
        if (c == '(') depth++
        if (c == ')') {
            depth--
            if (depth == 0) break
        }
        if (depth >= 1) params.append(c)
        i++
    }
    // Strip comments first: a ')' or ':' inside a comment (e.g. the
    // "revisi 7" note in CartAdapter's Holder) must not create a
    // phantom parameter or truncate the list.
    val clean = params.toString()
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//.*"), "")
    return clean.split(",").mapNotNull { part ->
        val type = part.substringAfter(":", "").trim()
            .removeSuffix("?").substringAfterLast(".").trim()
        if (type.isEmpty()) null else type
    }
}

private fun declaredTypes(text: String): Map<String, String> {
    val out = mutableMapOf<String, String>()
    Regex("""\b(?:val|var)\s+(\w+)\s*:\s*([\w.]+)\??""")
        .findAll(text).forEach { m ->
            out.putIfAbsent(m.groupValues[1], simpleType(m.groupValues[2]))
        }
    return out
}

/** Member-function boundary: exactly 4 spaces of indent. Local `fun`
 *  declarations and anonymous-adapter methods sit deeper (8+ spaces)
 *  and must NOT stop the scan — the layout they need belongs to the
 *  enclosing show* function. */
private val funBoundaryRe = Regex("""^    (private\s+)?(fun|override\s+fun)\s""")

/** R.layout.X, excluding the framework's android.R.layout.* (e.g. a
 *  Spinner's simple_list_item_1 is not one of our layouts). */
private fun findLayoutRef(line: String): String? {
    Regex("""R\.layout\.(\w+)""").findAll(line).forEach { m ->
        val before = line.substring(0, m.range.first)
        if (!before.endsWith("android.")) return m.groupValues[1]
    }
    return null
}

/** Layout inflated into `receiver` near line idx (0-based), or the nearest
 *  R.layout above the line when the receiver cannot be tied to an
 *  assignment (e.g. the screen's `view`, or a bare Activity lookup). */
private fun resolveLayout(
    lines: List<String>,
    idx: Int,
    receiver: String?
): String? {
    if (receiver != null) {
        for (j in idx downTo maxOf(0, idx - 400)) {
            if (Regex("""\b${Regex.escape(receiver)}\s*=""").containsMatchIn(lines[j])) {
                for (k in j..minOf(j + 2, lines.size - 1)) {
                    findLayoutRef(lines[k])?.let { return it }
                }
            }
            if (funBoundaryRe.containsMatchIn(lines[j])) break
        }
    }
    for (j in idx downTo maxOf(0, idx - 400)) {
        findLayoutRef(lines[j])?.let { return it }
        if (funBoundaryRe.containsMatchIn(lines[j])) break
    }
    return null
}

fun main() {
    val root = findProjectRoot()
    val resDir = File(root, "app/src/main/res")
    val javaDir = File(root, "app/src/main/java")
    val layouts = readLayouts(resDir)
    val globalTags = mutableMapOf<String, MutableSet<String>>()
    layouts.values.forEach { ids ->
        ids.forEach { (id, tags) ->
            globalTags.getOrPut(id) { mutableSetOf() }.addAll(tags)
        }
    }

    val explicitRe =
        Regex("""(?:(\w+)\.)?findViewById<([\w.]+)>\s*\(\s*R\.id\.(\w+)""")
    val inferredRe =
        Regex("""(?:(\w+)\.)?findViewById\s*\(\s*R\.id\.(\w+)""")

    javaDir.walkTopDown().filter { it.name.endsWith(".kt") }.forEach { file ->
        val rel = file.relativeTo(root).path
        val text = file.readText()
        val types = declaredTypes(text)
        val params = holderParams(text)
        val lines = text.lines()
        lines.forEachIndexed { idx, line ->
            val lineNo = idx + 1
            // Explicit casts first; skip the same occurrence as inferred.
            val explicitSpans = mutableListOf<IntRange>()
            explicitRe.findAll(line).forEach { m ->
                explicitSpans.add(m.range)
                checkOne(
                    rel, lineNo, m.groupValues[3],
                    simpleType(m.groupValues[2]), layouts, globalTags,
                    lines, idx, m.groupValues[1].ifEmpty { null }
                )
            }
            inferredRe.findAll(line).forEach { m ->
                if (explicitSpans.any { it.contains(m.range.first) }) return@forEach
                val ident = m.groupValues[2]
                val receiver = m.groupValues[1].ifEmpty { null }
                var cast: String? = null
                val assign = Regex("""(\w+)\s*=\s*(?:\w+\.)?findViewById""")
                    .find(line)?.groupValues?.get(1)
                if (assign != null) cast = types[assign]
                if (cast == null && params.isNotEmpty()) {
                    var start: Int? = null
                    for (j in idx downTo maxOf(0, idx - 30)) {
                        if ("Holder(" in lines[j]) { start = j; break }
                    }
                    if (start != null) {
                        val call = lines.subList(start, idx + 1).joinToString("\n")
                        val args = Regex("""findViewById\s*\(\s*R\.id\.(\w+)""")
                            .findAll(call).map { it.groupValues[1] }.toList()
                        val pos = args.indexOf(ident)
                        if (pos >= 0 && pos < params.size) cast = params[pos]
                    }
                }
                if (cast == null) {
                    checkCast("$rel:$lineNo inferred type of R.id.$ident resolvable", false)
                } else {
                    checkOne(
                        rel, lineNo, ident, cast, layouts, globalTags,
                        lines, idx, receiver
                    )
                }
            }
        }
    }

    println("view-cast checks: $castChecks, failures: $castFailures")
    if (castFailures > 0) {
        println("VIEW CAST TEST: FAIL ($castFailures mismatches)")
        kotlin.system.exitProcess(1)
    } else {
        println("VIEW CAST TEST: PASS")
    }
}

private fun checkOne(
    rel: String,
    lineNo: Int,
    ident: String,
    cast: String,
    layouts: Map<String, Map<String, Set<String>>>,
    globalTags: Map<String, Set<String>>,
    lines: List<String>,
    idx: Int,
    receiver: String?
) {
    val where = "$rel:$lineNo R.id.$ident cast to $cast"
    if (cast == "View") {
        checkCast("$where (any view is a View)", true)
        return
    }
    val layout = resolveLayout(lines, idx, receiver)
    val tagsInLayout = layout?.let { layouts[it]?.get(ident) }
    when {
        tagsInLayout != null -> {
            val bad = tagsInLayout.filterNot { isSubclassOrSame(it, cast) }
            checkCast("$where; <$layout> has <${tagsInLayout.joinToString()}>", bad.isEmpty())
        }
        globalTags[ident] == null -> {
            checkCast("$where; id missing from every layout", false)
        }
        else -> {
            // Id lives in a different layout than the one resolved here
            // (e.g. a dialog's view, or a row view): the resolved layout
            // is only an approximation, so accept any globally compatible
            // tag and note it for the record.
            val ok = globalTags[ident]!!.any { isSubclassOrSame(it, cast) }
            println(
                "REVIEW: $where; not in <$layout>, " +
                    "global tags <${globalTags[ident]!!.joinToString()}>"
            )
            checkCast("$where; globally compatible", ok)
        }
    }
}
