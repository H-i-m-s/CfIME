package com.kingzcheung.xime.association

/**
 * 基准录制用的最小接口：录制逻辑只认这几个方法，换实现不用改录制代码。
 * 方法语义见 [NgramTrie]，[FlatNgramTrie] 必须与它逐条一致。
 */
internal interface NgramIndex {
    fun insert(ngram: List<String>, count: Int = 1)
    fun getFrequency(ngram: List<String>): Float
    fun next(prefix: List<String>): List<Pair<String, Float>>
    fun observations(prefix: List<String>): Long
    fun getAllEntries(): List<Pair<List<String>, Int>>
    fun clear()
    fun size(): Int
}

/** 旧实现（每个节点一个哈希表）的薄适配。 */
internal class LegacyNgramIndex : NgramIndex {
    private val trie = NgramTrie()

    override fun insert(ngram: List<String>, count: Int) = trie.insert(ngram, count)
    override fun getFrequency(ngram: List<String>): Float = trie.getFrequency(ngram)
    override fun next(prefix: List<String>): List<Pair<String, Float>> = trie.next(prefix)
    override fun observations(prefix: List<String>): Long = trie.observations(prefix)
    override fun getAllEntries(): List<Pair<List<String>, Int>> = trie.getAllEntries()
    override fun clear() = trie.clear()
    override fun size(): Int = trie.size()
}

/** 扁平数组实现的薄适配。 */
internal class FlatNgramIndex : NgramIndex {
    private val trie = FlatNgramTrie()

    override fun insert(ngram: List<String>, count: Int) = trie.insert(ngram, count)
    override fun getFrequency(ngram: List<String>): Float = trie.getFrequency(ngram)
    override fun next(prefix: List<String>): List<Pair<String, Float>> = trie.next(prefix)
    override fun observations(prefix: List<String>): Long = trie.observations(prefix)
    override fun getAllEntries(): List<Pair<List<String>, Int>> = trie.getAllEntries()
    override fun clear() = trie.clear()
    override fun size(): Int = trie.size()
}

/** 从空索引插入一份记录列表。 */
internal fun NgramIndex.filledWith(records: List<LearnedSequence>): NgramIndex = also { index ->
    records.forEach { index.insert(it.tokens, it.count) }
}
