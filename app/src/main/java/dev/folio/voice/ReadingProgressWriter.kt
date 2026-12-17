package dev.folio.voice

import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** An ordered, application-lifetime writer for the current reading position. */
internal class ReadingProgressWriter(private val app:Folio) {
    private sealed interface Command {
        data class Position(val book:String,val pos:Int,val done:Boolean,val start:Int,val read:Int):Command
        data class Barrier(val completion:CompletableDeferred<Unit>):Command
    }
    private val commands=Channel<Command>(Channel.UNLIMITED)

    init {
        app.scope.launch(Dispatchers.IO) {
            for(first in commands) {
                if(first is Command.Barrier){
                    first.completion.complete(Unit)
                    continue
                }
                val latest=linkedMapOf<String,Command.Position>()
                val counts=linkedMapOf<Pair<String,Int>,Int>()
                fun collect(position:Command.Position){
                    latest[position.book]=position
                    val key=position.book to position.start
                    counts[key]=maxOf(counts[key] ?: 0,position.read)
                }
                collect(first as Command.Position)
                // Combine an utterance completion with the next position. User input
                // never awaits this short persistence window.
                delay(80)
                var barrier:Command.Barrier?=null
                while(true){
                    when(val command=commands.tryReceive().getOrNull()){
                        is Command.Position -> collect(command)
                        is Command.Barrier -> {barrier=command;break}
                        null -> break
                    }
                }
                try {
                    app.db.withTransaction {
                        for((key,read) in counts) app.dao.recordRead(key.first,key.second,read)
                        for(position in latest.values) app.dao.position(position.book,position.pos,position.done)
                    }
                    barrier?.completion?.complete(Unit)
                } catch(e:CancellationException){barrier?.completion?.cancel();throw e}
                catch(e:Exception){
                    barrier?.completion?.completeExceptionally(e)
                    // Keep the reader usable even if storage fails, and tell the user.
                    withContext(Dispatchers.Main){app.player.fail("Unable to save reading progress. ${e.message.orEmpty()}")}
                }
            }
        }
    }

    fun save(reading:Reading){
        val book=reading.book ?: return
        val chapter=reading.chapter ?: return
        commands.trySend(Command.Position(book.id,reading.pos,reading.done,chapter.start,reading.readCount(chapter)))
    }

    /** Wait for earlier saves before reopening a book, restoring a backup or deleting it. */
    suspend fun flush(){
        val completion=CompletableDeferred<Unit>()
        commands.send(Command.Barrier(completion))
        completion.await()
    }
}
