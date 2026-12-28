package com.lexilight.app.core

/**
 * 本地词形还原：阅读点词遇到非原形（复数、时态、比较级、副词等）时，
 * 生成候选原形列表，交给调用方在本地词库里逐个精确匹配。
 * 纯规则 + 高频不规则词表，不依赖网络。
 */
object WordLemmatizer {
    data class Candidate(val word: String, val form: String)

    /** 常见不规则变形 → (原形, 词形标签) */
    private val IRREGULAR: Map<String, Pair<String, String>> = buildMap {
        fun putAll(lemma: String, form: String, vararg variants: String) {
            variants.forEach { put(it, lemma to form) }
        }
        // be
        putAll("be", "过去式", "was", "were")
        putAll("be", "过去分词", "been")
        putAll("be", "现在分词", "being")
        putAll("be", "三单", "is", "are", "am")
        // 高频不规则动词
        putAll("go", "过去式", "went"); putAll("go", "过去分词", "gone"); putAll("go", "现在分词", "going"); putAll("go", "三单", "goes")
        putAll("have", "过去式/过去分词", "had"); putAll("have", "三单", "has"); putAll("have", "现在分词", "having")
        putAll("do", "过去式", "did"); putAll("do", "过去分词", "done"); putAll("do", "三单", "does"); putAll("do", "现在分词", "doing")
        putAll("say", "过去式/过去分词", "said"); putAll("say", "三单", "says"); putAll("say", "现在分词", "saying")
        putAll("get", "过去式", "got"); putAll("get", "过去分词", "got", "gotten"); putAll("get", "现在分词", "getting"); putAll("get", "三单", "gets")
        putAll("make", "过去式/过去分词", "made"); putAll("make", "现在分词", "making"); putAll("make", "三单", "makes")
        putAll("take", "过去式", "took"); putAll("take", "过去分词", "taken"); putAll("take", "现在分词", "taking"); putAll("take", "三单", "takes")
        putAll("see", "过去式", "saw"); putAll("see", "过去分词", "seen"); putAll("see", "现在分词", "seeing"); putAll("see", "三单", "sees")
        putAll("come", "过去式", "came"); putAll("come", "现在分词", "coming"); putAll("come", "三单", "comes")
        putAll("know", "过去式", "knew"); putAll("know", "过去分词", "known"); putAll("know", "现在分词", "knowing"); putAll("know", "三单", "knows")
        putAll("give", "过去式", "gave"); putAll("give", "过去分词", "given"); putAll("give", "现在分词", "giving"); putAll("give", "三单", "gives")
        putAll("find", "过去式/过去分词", "found"); putAll("find", "现在分词", "finding"); putAll("find", "三单", "finds")
        putAll("think", "过去式/过去分词", "thought"); putAll("think", "现在分词", "thinking"); putAll("think", "三单", "thinks")
        putAll("tell", "过去式/过去分词", "told"); putAll("tell", "现在分词", "telling"); putAll("tell", "三单", "tells")
        putAll("become", "过去式", "became"); putAll("become", "现在分词", "becoming")
        putAll("leave", "过去式/过去分词", "left"); putAll("leave", "现在分词", "leaving")
        putAll("feel", "过去式/过去分词", "felt"); putAll("feel", "现在分词", "feeling")
        putAll("put", "过去式/过去分词", "put"); putAll("put", "现在分词", "putting")
        putAll("mean", "过去式/过去分词", "meant"); putAll("mean", "现在分词", "meaning"); putAll("mean", "三单", "means")
        putAll("keep", "过去式/过去分词", "kept"); putAll("keep", "现在分词", "keeping")
        putAll("let", "过去式/过去分词", "let"); putAll("let", "现在分词", "letting")
        putAll("begin", "过去式", "began"); putAll("begin", "过去分词", "begun"); putAll("begin", "现在分词", "beginning")
        putAll("show", "过去式", "showed"); putAll("show", "过去分词", "shown", "showed"); putAll("show", "现在分词", "showing")
        putAll("hear", "过去式/过去分词", "heard"); putAll("hear", "现在分词", "hearing")
        putAll("run", "过去式", "ran"); putAll("run", "现在分词", "running"); putAll("run", "三单", "runs")
        putAll("hold", "过去式/过去分词", "held"); putAll("hold", "现在分词", "holding")
        putAll("bring", "过去式/过去分词", "brought"); putAll("bring", "现在分词", "bringing")
        putAll("write", "过去式", "wrote"); putAll("write", "过去分词", "written"); putAll("write", "现在分词", "writing")
        putAll("sit", "过去式/过去分词", "sat"); putAll("sit", "现在分词", "sitting")
        putAll("stand", "过去式/过去分词", "stood"); putAll("stand", "现在分词", "standing")
        putAll("lose", "过去式/过去分词", "lost"); putAll("lose", "现在分词", "losing")
        putAll("pay", "过去式/过去分词", "paid"); putAll("pay", "现在分词", "paying")
        putAll("meet", "过去式/过去分词", "met"); putAll("meet", "现在分词", "meeting")
        putAll("set", "过去式/过去分词", "set"); putAll("set", "现在分词", "setting")
        putAll("learn", "过去式/过去分词", "learned", "learnt"); putAll("learn", "现在分词", "learning")
        putAll("lead", "过去式/过去分词", "led"); putAll("lead", "现在分词", "leading")
        putAll("understand", "过去式/过去分词", "understood")
        putAll("speak", "过去式", "spoke"); putAll("speak", "过去分词", "spoken"); putAll("speak", "现在分词", "speaking")
        putAll("read", "过去式/过去分词", "read"); putAll("read", "现在分词", "reading")
        putAll("spend", "过去式/过去分词", "spent"); putAll("spend", "现在分词", "spending")
        putAll("grow", "过去式", "grew"); putAll("grow", "过去分词", "grown"); putAll("grow", "现在分词", "growing")
        putAll("win", "过去式/过去分词", "won"); putAll("win", "现在分词", "winning")
        putAll("buy", "过去式/过去分词", "bought"); putAll("buy", "现在分词", "buying")
        putAll("die", "过去式/过去分词", "died"); putAll("die", "现在分词", "dying")
        putAll("send", "过去式/过去分词", "sent"); putAll("send", "现在分词", "sending")
        putAll("build", "过去式/过去分词", "built"); putAll("build", "现在分词", "building")
        putAll("fall", "过去式", "fell"); putAll("fall", "过去分词", "fallen"); putAll("fall", "现在分词", "falling")
        putAll("cut", "过去式/过去分词", "cut"); putAll("cut", "现在分词", "cutting")
        putAll("eat", "过去式", "ate"); putAll("eat", "过去分词", "eaten"); putAll("eat", "现在分词", "eating")
        putAll("drive", "过去式", "drove"); putAll("drive", "过去分词", "driven"); putAll("drive", "现在分词", "driving")
        putAll("wear", "过去式", "wore"); putAll("wear", "过去分词", "worn"); putAll("wear", "现在分词", "wearing")
        putAll("drink", "过去式", "drank"); putAll("drink", "过去分词", "drunk"); putAll("drink", "现在分词", "drinking")
        putAll("sleep", "过去式/过去分词", "slept"); putAll("sleep", "现在分词", "sleeping")
        putAll("catch", "过去式/过去分词", "caught"); putAll("catch", "现在分词", "catching")
        putAll("teach", "过去式/过去分词", "taught"); putAll("teach", "现在分词", "teaching")
        putAll("fight", "过去式/过去分词", "fought"); putAll("fight", "现在分词", "fighting")
        putAll("seek", "过去式/过去分词", "sought"); putAll("seek", "现在分词", "seeking")
        putAll("draw", "过去式", "drew"); putAll("draw", "过去分词", "drawn"); putAll("draw", "现在分词", "drawing")
        putAll("break", "过去式", "broke"); putAll("break", "过去分词", "broken"); putAll("break", "现在分词", "breaking")
        putAll("choose", "过去式", "chose"); putAll("choose", "过去分词", "chosen"); putAll("choose", "现在分词", "choosing")
        putAll("forget", "过去式", "forgot"); putAll("forget", "过去分词", "forgotten"); putAll("forget", "现在分词", "forgetting")
        putAll("forgive", "过去式", "forgave"); putAll("forgive", "过去分词", "forgiven")
        putAll("hide", "过去式", "hid"); putAll("hide", "过去分词", "hidden"); putAll("hide", "现在分词", "hiding")
        putAll("ride", "过去式", "rode"); putAll("ride", "过去分词", "ridden"); putAll("ride", "现在分词", "riding")
        putAll("rise", "过去式", "rose"); putAll("rise", "过去分词", "risen"); putAll("rise", "现在分词", "rising")
        putAll("shake", "过去式", "shook"); putAll("shake", "过去分词", "shaken"); putAll("shake", "现在分词", "shaking")
        putAll("steal", "过去式", "stole"); putAll("steal", "过去分词", "stolen"); putAll("steal", "现在分词", "stealing")
        putAll("swim", "过去式", "swam"); putAll("swim", "过去分词", "swum"); putAll("swim", "现在分词", "swimming")
        putAll("throw", "过去式", "threw"); putAll("throw", "过去分词", "thrown"); putAll("throw", "现在分词", "throwing")
        putAll("wake", "过去式", "woke"); putAll("wake", "过去分词", "woken"); putAll("wake", "现在分词", "waking")
        putAll("bear", "过去式", "bore"); putAll("bear", "过去分词", "born", "borne")
        putAll("beat", "过去式", "beat"); putAll("beat", "过去分词", "beaten"); putAll("beat", "现在分词", "beating")
        putAll("bend", "过去式/过去分词", "bent"); putAll("bind", "过去式/过去分词", "bound")
        putAll("burn", "过去式/过去分词", "burnt", "burned"); putAll("deal", "过去式/过去分词", "dealt")
        putAll("feed", "过去式/过去分词", "fed"); putAll("flee", "过去式/过去分词", "fled")
        putAll("hang", "过去式/过去分词", "hung"); putAll("lay", "过去式/过去分词", "laid"); putAll("lay", "现在分词", "laying")
        putAll("lie", "过去式", "lay"); putAll("lie", "过去分词", "lain"); putAll("lie", "现在分词", "lying")
        putAll("light", "过去式/过去分词", "lit", "lighted"); putAll("sing", "过去式", "sang"); putAll("sing", "过去分词", "sung")
        putAll("sink", "过去式", "sank"); putAll("sink", "过去分词", "sunk"); putAll("spin", "过去式/过去分词", "spun")
        putAll("split", "过去式/过去分词", "split"); putAll("spread", "过去式/过去分词", "spread")
        putAll("stick", "过去式/过去分词", "stuck"); putAll("strike", "过去式/过去分词", "struck")
        putAll("swear", "过去式", "swore"); putAll("swear", "过去分词", "sworn"); putAll("sweep", "过去式/过去分词", "swept")
        putAll("swing", "过去式/过去分词", "swung"); putAll("tear", "过去式", "tore"); putAll("tear", "过去分词", "torn")
        putAll("weave", "过去式", "wove"); putAll("weave", "过去分词", "woven"); putAll("weep", "过去式/过去分词", "wept")
        putAll("wind", "过去式/过去分词", "wound"); putAll("wring", "过去式/过去分词", "wrung")
        // 不规则名词复数
        putAll("child", "复数", "children"); putAll("man", "复数", "men"); putAll("woman", "复数", "women")
        putAll("person", "复数", "people"); putAll("foot", "复数", "feet"); putAll("tooth", "复数", "teeth")
        putAll("goose", "复数", "geese"); putAll("mouse", "复数", "mice"); putAll("louse", "复数", "lice")
        putAll("ox", "复数", "oxen"); putAll("datum", "复数", "data"); putAll("medium", "复数", "media")
        putAll("criterion", "复数", "criteria"); putAll("phenomenon", "复数", "phenomena")
        putAll("analysis", "复数", "analyses"); putAll("basis", "复数", "bases"); putAll("crisis", "复数", "crises")
        putAll("diagnosis", "复数", "diagnoses"); putAll("hypothesis", "复数", "hypotheses")
        putAll("parenthesis", "复数", "parentheses"); putAll("thesis", "复数", "theses"); putAll("axis", "复数", "axes")
        putAll("stimulus", "复数", "stimuli"); putAll("fungus", "复数", "fungi"); putAll("cactus", "复数", "cacti")
        putAll("focus", "复数", "foci"); putAll("nucleus", "复数", "nuclei"); putAll("radius", "复数", "radii")
        putAll("alumnus", "复数", "alumni"); putAll("formula", "复数", "formulae"); putAll("index", "复数", "indices")
        putAll("appendix", "复数", "appendices"); putAll("matrix", "复数", "matrices"); putAll("vertex", "复数", "vertices")
        // 不规则比较级 / 最高级
        putAll("good", "比较级", "better"); putAll("good", "最高级", "best")
        putAll("bad", "比较级", "worse"); putAll("bad", "最高级", "worst")
        putAll("many", "比较级", "more"); putAll("many", "最高级", "most")
        putAll("much", "比较级", "more"); putAll("much", "最高级", "most")
        putAll("little", "比较级", "less"); putAll("little", "最高级", "least")
        putAll("far", "比较级", "farther", "further"); putAll("far", "最高级", "farthest", "furthest")
        putAll("old", "比较级", "elder", "older"); putAll("old", "最高级", "eldest", "oldest")
    }

    /** 返回按可能性排序的候选原形；若输入本身已在词库中，调用方应先做精确匹配 */
    fun candidates(input: String): List<Candidate> {
        val w = input.trim().lowercase().trim('\'')
        if (w.length < 3) return emptyList()
        val out = LinkedHashMap<String, String>()

        fun add(word: String, form: String) {
            if (word.length >= 2 && word != w) out.putIfAbsent(word, form)
        }

        IRREGULAR[w]?.let { (lemma, form) -> add(lemma, form) }

        // 所有格
        if (w.endsWith("'s")) add(w.removeSuffix("'s"), "所有格")
        if (w.endsWith("s'")) add(w.removeSuffix("s'"), "所有格")

        // 规则形态：按后缀匹配，优先更长的后缀
        when {
            w.endsWith("ies") && w.length > 4 -> {
                add(w.dropLast(3) + "y", "复数/三单/过去式")
                add(w.dropLast(1), "复数/三单") // ties → tie、lies → lie
            }
            w.endsWith("ied") && w.length > 4 -> add(w.dropLast(3) + "y", "过去式")
            w.endsWith("ves") && w.length > 4 -> {
                add(w.dropLast(3) + "f", "复数")
                add(w.dropLast(3) + "fe", "复数")
            }
        }

        if (w.endsWith("ing") && w.length > 5) {
            val stem = w.dropLast(3)
            add(stem, "现在分词")
            add(stem + "e", "现在分词")
            if (stem.endsWith("ie")) add(stem.dropLast(2) + "y", "现在分词")
            if (isDoubled(stem)) add(stem.dropLast(1), "现在分词")
        }
        if (w.endsWith("ed") && w.length > 4) {
            val stem = w.dropLast(2)
            add(stem, "过去式/过去分词")
            add(stem + "e", "过去式/过去分词")
            if (isDoubled(stem)) add(stem.dropLast(1), "过去式/过去分词")
            if (stem.endsWith("i")) add(stem.dropLast(1) + "y", "过去式/过去分词")
        }
        if (w.endsWith("er") && w.length > 4) {
            val stem = w.dropLast(2)
            add(stem, "比较级")
            add(stem + "e", "比较级")
            if (isDoubled(stem)) add(stem.dropLast(1), "比较级")
            if (stem.endsWith("i")) add(stem.dropLast(1) + "y", "比较级")
        }
        if (w.endsWith("est") && w.length > 5) {
            val stem = w.dropLast(3)
            add(stem, "最高级")
            add(stem + "e", "最高级")
            if (isDoubled(stem)) add(stem.dropLast(1), "最高级")
            if (stem.endsWith("i")) add(stem.dropLast(1) + "y", "最高级")
        }
        if (w.endsWith("ly") && w.length > 4) {
            add(w.dropLast(2), "副词")
            if (w.endsWith("ily")) add(w.dropLast(3) + "y", "副词") // happily → happy
        }
        if (w.endsWith("es") && w.length > 4) add(w.dropLast(2), "复数/三单")
        if (w.endsWith("s") && w.length > 3) add(w.dropLast(1), "复数/三单")

        return out.map { (word, form) -> Candidate(word, form) }
    }

    /** 判断词干是否来自「单元音 + 单辅音双写」，如 runn→run、stopp→stop */
    private fun isDoubled(stem: String): Boolean {
        if (stem.length < 3) return false
        val last = stem.last()
        if (last !in 'b'..'z' || last in setOf('w', 'x', 'y')) return false
        if (stem[stem.length - 2] != last) return false
        return stem[stem.length - 3] in setOf('a', 'e', 'i', 'o', 'u')
    }
}
