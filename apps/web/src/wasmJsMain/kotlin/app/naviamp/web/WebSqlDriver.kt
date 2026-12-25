@file:OptIn(ExperimentalWasmJsInterop::class)

package app.naviamp.web

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/** SQLite (sql.js) en memoria. La app consulta sin esperar, así que no vale el driver web oficial. */
internal class WebSqlDriver : SqlDriver {
    private val listeners = mutableMapOf<String, MutableSet<Query.Listener>>()
    private var transaction: WebTransaction? = null

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        val cursor = nazmoDb.query(sql, bind(sql, parameters, binders))
        return try { QueryResult.Value(mapper(WebCursor(cursor)).value) } finally { nazmoDb.cerrar(cursor) }
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = QueryResult.Value(nazmoDb.run(sql, bind(sql, parameters, binders)).toLong())

    private fun bind(sql: String, parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?): JsArray<JsAny?> {
        val statement = WebStatement(parameters, sql.contains("LIMIT", ignoreCase = true))
        binders?.invoke(statement)
        return statement.values
    }

    override fun newTransaction(): QueryResult<Transacter.Transaction> {
        val parent = transaction
        if (parent == null) {
            nazmoDb.transaccion(true)
            nazmoDb.run("BEGIN", JsArray())
        }
        return QueryResult.Value(WebTransaction(parent).also { transaction = it })
    }

    override fun currentTransaction(): Transacter.Transaction? = transaction

    private inner class WebTransaction(override val enclosingTransaction: WebTransaction?) : Transacter.Transaction() {
        override fun endTransaction(successful: Boolean): QueryResult<Unit> {
            if (enclosingTransaction == null) {
                try { nazmoDb.run(if (successful) "COMMIT" else "ROLLBACK", JsArray()) }
                finally { transaction = null; nazmoDb.transaccion(false) }
            } else {
                transaction = enclosingTransaction
            }
            return QueryResult.Unit
        }
    }

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) {
        queryKeys.forEach { listeners.getOrPut(it) { linkedSetOf() }.add(listener) }
    }

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) {
        queryKeys.forEach { listeners[it]?.remove(listener) }
    }

    override fun notifyListeners(vararg queryKeys: String) {
        queryKeys.flatMap { listeners[it].orEmpty() }.distinct().forEach(Query.Listener::queryResultsChanged)
    }

    override fun close() = Unit
}

private class WebStatement(count: Int, private val limited: Boolean) : SqlPreparedStatement {
    val values = JsArray<JsAny?>().also { array -> repeat(count) { array[it] = null } }
    override fun bindBytes(index: Int, bytes: ByteArray?) { values[index] = bytes?.toJsBytes() }
    /** «Sin límite» llega como Long.MAX_VALUE, que en JavaScript deja de ser un entero y LIMIT no lo admite. */
    override fun bindLong(index: Int, long: Long?) {
        values[index] = (if (limited && long == Long.MAX_VALUE) Int.MAX_VALUE.toLong() else long)?.toDouble()?.toJsNumber()
    }
    override fun bindDouble(index: Int, double: Double?) { values[index] = double?.toJsNumber() }
    override fun bindString(index: Int, string: String?) { values[index] = string?.toJsString() }
    override fun bindBoolean(index: Int, boolean: Boolean?) { values[index] = boolean?.let { if (it) 1 else 0 }?.toJsNumber() }
}

private class WebCursor(private val cursor: JsAny) : SqlCursor {
    override fun next(): QueryResult<Boolean> = QueryResult.Value(nazmoDb.next(cursor))
    override fun getString(index: Int): String? = read(index) { nazmoDb.texto(cursor, index) }
    override fun getLong(index: Int): Long? = read(index) { nazmoDb.numero(cursor, index).toLong() }
    override fun getDouble(index: Int): Double? = read(index) { nazmoDb.numero(cursor, index) }
    override fun getBytes(index: Int): ByteArray? = read(index) { nazmoDb.bytes(cursor, index).toByteArray() }
    override fun getBoolean(index: Int): Boolean? = getLong(index)?.let { it != 0L }
    private inline fun <T> read(index: Int, value: () -> T): T? = if (nazmoDb.esNulo(cursor, index)) null else value()
}
