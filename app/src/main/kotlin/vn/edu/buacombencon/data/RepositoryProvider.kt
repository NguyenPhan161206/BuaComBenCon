package vn.edu.buacombencon.data

import android.content.Context
import vn.edu.buacombencon.data.remote.SessionStorage
import vn.edu.buacombencon.data.remote.SupabaseRepository
import java.util.concurrent.atomic.AtomicLong

/**
 * Holds the active Supabase connection across Activity recreation and tracks
 * session generations so late async responses from a previous account are ignored.
 */
internal object RepositoryProvider {
    @Volatile
    var remote: SupabaseRepository? = null

    private val generation = AtomicLong(0L)

    fun currentGeneration(): Long = generation.get()

    fun nextGeneration(): Long = generation.incrementAndGet()

    fun sessionStorage(context: Context): SessionStorage =
        SessionStorage(context.applicationContext)
}