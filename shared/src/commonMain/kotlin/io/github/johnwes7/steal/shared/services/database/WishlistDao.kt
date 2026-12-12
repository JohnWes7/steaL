package io.github.johnwes7.steal.shared.services.database

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import io.github.johnwes7.steal.shared.models.app.WishlistItem
import io.github.johnwes7.steal.shared.models.settings.AppRegion
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

/**
 * 读写 `wishlist_items` 表；只给 `WishlistRepository` 用，界面和 ViewModel 不直接碰它。
 * Reads and writes the `wishlist_items` table; only `WishlistRepository` uses it, never the UI or ViewModels.
 */
@Dao
interface WishlistDao {

    /**
     * 整张愿望单，新加的在前；表一改就发出新列表。
     * The whole wishlist, newest first; emits a new list whenever the table changes.
     */
    @Query("SELECT * FROM wishlist_items ORDER BY added_at DESC")
    fun observeItems(): Flow<List<WishlistItem>>

    /**
     * 加入一个游戏；同一个 appID 已经在表里时整行覆盖。
     * Adds a game, replacing the whole row when the appID is already in the table.
     */
    @Upsert
    suspend fun upsert(item: WishlistItem)

    /**
     * 按 appID 移除一个游戏；不在表里时什么也不做。
     * Removes a game by appID; does nothing when it isn't in the table.
     */
    @Query("DELETE FROM wishlist_items WHERE app_id = :appID")
    suspend fun delete(appID: Int)

    /**
     * 写回一个游戏的 ITAD UUID；这一行已经被移除时什么也不做，不会重新建出来。
     * Writes back a game's ITAD UUID; does nothing when the row has been removed, so it is never recreated.
     */
    @Query("UPDATE wishlist_items SET itad_id = :itadID WHERE app_id = :appID")
    suspend fun updateItadID(appID: Int, itadID: String)

    /**
     * 写回一个游戏的发售状态和核对时间；这一行已经被移除时什么也不做。
     * Writes back a game's release status and check time; does nothing when the row has been removed.
     */
    @Query(
        "UPDATE wishlist_items SET is_coming_soon = :isComingSoon, release_checked_at = :checkedAt " +
            "WHERE app_id = :appID",
    )
    suspend fun updateReleaseStatus(appID: Int, isComingSoon: Boolean, checkedAt: Instant)

    /**
     * 写回一个游戏的已知最低价（价格 [amount] 和地区 [region] 两列一起写）；这一行已经被移除时什么也不做。
     * Writes back a game's known low, setting the price [amount] and the [region] columns together; does nothing
     * when the row has been removed.
     */
    @Query(
        "UPDATE wishlist_items SET known_low_amount = :amount, known_low_region = :region " +
            "WHERE app_id = :appID",
    )
    suspend fun updateKnownLow(appID: Int, amount: Int, region: AppRegion)

    /**
     * 清空一个游戏的已知最低价；这一行已经被移除时什么也不做。
     * Clears a game's known low; does nothing when the row has been removed.
     *
     * 两列都要设成 NULL：Room 只有在嵌入的列全是 NULL 时才把 `knownLow` 读成 `null`。
     * Both columns must become NULL: Room reads `knownLow` as `null` only when every embedded column is NULL.
     */
    @Query("UPDATE wishlist_items SET known_low_amount = NULL, known_low_region = NULL WHERE app_id = :appID")
    suspend fun clearKnownLow(appID: Int)
}
