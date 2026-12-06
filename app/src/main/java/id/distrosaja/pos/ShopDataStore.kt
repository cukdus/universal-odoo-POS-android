package id.distrosaja.pos

/**
 * In-memory shop data store (v0.12.0, revisi 1): the last
 * successfully loaded cashier data, kept in the process so a
 * rotation or a return from another screen does NOT reload from
 * the server — the cashier reuses this data instantly, with no
 * network call and no delay for the customer waiting at the till.
 *
 * A reload happens ONLY on: first load after login, explicit
 * "Muat Ulang" (hamburger menu), or when there is no data here
 * AND no disk cache. The v0.10.0 disk cache (pos_cache.json) stays
 * as the offline fallback; this store is the fast path.
 *
 * Keyed by (server URL, database, POS config id): changing any of
 * them makes the stored data stale, so [get] returns null and the
 * cashier loads fresh. The store lives in a Kotlin object, so it
 * survives activity recreation (rotation) but NOT a process
 * restart — a fresh launch still loads from the server / disk
 * cache, exactly like before.
 *
 * Pure Kotlin — covered by manual-build/tests/LogicTests.kt.
 */
data class StoredShopData(val data: CachedShopData, val fromCache: Boolean)

object ShopDataStore {

    private var key: String? = null
    private var stored: StoredShopData? = null

    /** Stores [data] under [key]; [fromCache] says whether it came from the disk cache. */
    fun put(key: String, data: CachedShopData, fromCache: Boolean) {
        this.key = key
        stored = StoredShopData(data, fromCache)
    }

    /** The stored data for [key], or null when nothing was stored or the key differs. */
    fun get(key: String): StoredShopData? =
        if (this.key == key) stored else null

    /** True when [key] has stored data (used to decide whether a server load is needed). */
    fun has(key: String): Boolean = get(key) != null

    /** Forgets the stored data (e.g. the server/POS changed, or logout). */
    fun clear() {
        key = null
        stored = null
    }
}
