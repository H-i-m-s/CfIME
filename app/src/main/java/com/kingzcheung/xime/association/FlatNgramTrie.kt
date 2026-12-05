package com.kingzcheung.xime.association

/**
 * 学习数据的两层前缀索引，节点和边都放在连续数组里。
 *
 * 与 [NgramTrie] 方法签名、行为完全一致：由基准测试（`FlatNgramTrieBaselineTest`）拿旧实现
 * 录下的那份基准逐条比对，一字不差才算数。**尚未接入任何调用方**，接入见后续。
 *
 * 结构：
 * - 节点下标即节点号，根固定为 0；每个节点记第一条边、最后一条边、走到这里的次数。
 * - 每条边记 token 编号、子节点号、同一节点里的下一条边（-1 表示到底）。
 * - token 表把字符串与编号对上，边里只存编号，省掉四万次字符串比较。
 *
 * 构建就是沿路径往下走，每层在该节点的边链表里线性找 token：找到就往下走，没找到就在边数组
 * 末尾追加一条，挂到该节点边链表的**尾**。因此一个节点的出边顺序等于插入顺序，与旧实现
 * （插入顺序的 Map）一致；改成头插会让顺序反过来，联想候选的先后会跟着变。
 */
class FlatNgramTrie {

    private var firstEdge = IntArray(INITIAL_NODES) { -1 }
    private var lastEdge = IntArray(INITIAL_NODES) { -1 }
    private var nodeCount = IntArray(INITIAL_NODES)
    private var nodes = 1

    private var edgeToken = IntArray(INITIAL_EDGES)
    private var edgeChild = IntArray(INITIAL_EDGES)
    private var edgeNext = IntArray(INITIAL_EDGES) { -1 }
    private var edges = 0

    private val names = ArrayList<String>()
    private val ids = HashMap<String, Int>()

    fun insert(ngram: List<String>, count: Int = 1) {
        require(count > 0)
        if (ngram.isEmpty()) return

        var node = 0
        for (token in ngram) {
            node = childOrCreate(node, tokenId(token))
        }
        nodeCount[node] = Math.addExact(nodeCount[node], count)
    }

    fun getFrequency(ngram: List<String>): Float {
        if (ngram.isEmpty()) return 0f

        var node = 0
        for (index in 0 until ngram.size - 1) {
            node = childOf(node, ngram[index]) ?: return 0f
        }

        val total = successorsTotal(node)
        if (total == 0L) return 0f

        val last = childOf(node, ngram.last()) ?: return 0f
        return (nodeCount[last].toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun next(prefix: List<String>): List<Pair<String, Float>> {
        val node = nodeOf(prefix) ?: return emptyList()
        val total = successorsTotal(node).toFloat()
        if (total == 0f) return emptyList()

        val result = ArrayList<Pair<String, Float>>()
        var edge = firstEdge[node]
        while (edge != -1) {
            result += names[edgeToken[edge]] to nodeCount[edgeChild[edge]] / total
            edge = edgeNext[edge]
        }
        return result
    }

    /** How many continuations were observed after this prefix (0 when never seen). */
    fun observations(prefix: List<String>): Long {
        val node = nodeOf(prefix) ?: return 0L
        return successorsTotal(node)
    }

    fun getAllEntries(): List<Pair<List<String>, Int>> {
        val entries = ArrayList<Pair<List<String>, Int>>()
        collectEntries(0, ArrayList(), entries)
        return entries
    }

    fun clear() {
        nodes = 1
        firstEdge[0] = -1
        lastEdge[0] = -1
        nodeCount[0] = 0
        edges = 0
        names.clear()
        ids.clear()
    }

    fun size(): Int {
        var total = 0
        for (node in 0 until nodes) total += nodeCount[node]
        return total
    }

    private fun collectEntries(node: Int, path: MutableList<String>, entries: MutableList<Pair<List<String>, Int>>) {
        if (nodeCount[node] > 0) {
            entries += ArrayList(path) to nodeCount[node]
        }
        var edge = firstEdge[node]
        while (edge != -1) {
            path.add(names[edgeToken[edge]])
            collectEntries(edgeChild[edge], path, entries)
            path.removeAt(path.size - 1)
            edge = edgeNext[edge]
        }
    }

    /** 沿 prefix 走到节点；路上断掉返回 null。空 prefix 落在根上。 */
    private fun nodeOf(prefix: List<String>): Int? {
        var node = 0
        for (token in prefix) {
            node = childOf(node, token) ?: return null
        }
        return node
    }

    private fun childOf(node: Int, token: String): Int? {
        val id = ids[token] ?: return null
        var edge = firstEdge[node]
        while (edge != -1) {
            if (edgeToken[edge] == id) return edgeChild[edge]
            edge = edgeNext[edge]
        }
        return null
    }

    /** 该节点所有子节点的次数之和，走 Long，和旧实现同一套算法。 */
    private fun successorsTotal(node: Int): Long {
        var total = 0L
        var edge = firstEdge[node]
        while (edge != -1) {
            total += nodeCount[edgeChild[edge]]
            edge = edgeNext[edge]
        }
        return total
    }

    private fun childOrCreate(node: Int, token: Int): Int {
        var edge = firstEdge[node]
        while (edge != -1) {
            if (edgeToken[edge] == token) return edgeChild[edge]
            edge = edgeNext[edge]
        }

        if (nodes == nodeCount.size) growNodes()
        val child = nodes++
        firstEdge[child] = -1
        lastEdge[child] = -1
        nodeCount[child] = 0

        if (edges == edgeToken.size) growEdges()
        val created = edges++
        edgeToken[created] = token
        edgeChild[created] = child
        edgeNext[created] = -1

        // 挂到边链表尾部：顺序才等于插入顺序
        val tail = lastEdge[node]
        if (tail == -1) firstEdge[node] = created else edgeNext[tail] = created
        lastEdge[node] = created
        return child
    }

    private fun tokenId(token: String): Int {
        val existing = ids[token]
        if (existing != null) return existing
        val id = names.size
        names.add(token)
        ids[token] = id
        return id
    }

    private fun growNodes() {
        val capacity = nodeCount.size * 2
        firstEdge = firstEdge.copyOf(capacity)
        lastEdge = lastEdge.copyOf(capacity)
        nodeCount = nodeCount.copyOf(capacity)
    }

    private fun growEdges() {
        val capacity = edgeToken.size * 2
        edgeToken = edgeToken.copyOf(capacity)
        edgeChild = edgeChild.copyOf(capacity)
        edgeNext = edgeNext.copyOf(capacity)
    }

    private companion object {
        const val INITIAL_NODES = 256
        const val INITIAL_EDGES = 512
    }
}
