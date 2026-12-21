package app.n_zik.android.integration.bridge.command

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.bridge.CommandResponse
import app.n_zik.android.bridge.QueueMismatchResponse
import app.n_zik.android.integration.bridge.library.receiveBoundedText
import app.n_zik.android.integration.bridge.server.respondError
import app.n_zik.android.bridge.command.ListCommandExecutor
import app.n_zik.android.bridge.command.ListCommandResult

/** Contract §9: route, body (≤ 64 KiB), then the executor, whose outcome maps to one status. */
internal suspend fun ApplicationCall.handleCommand(
    route: String,
    commandExecutor: BridgeCommandExecutor,
    onCommandAccepted: () -> Unit,
) {
    if (!BridgeCommandParser.isKnown(route)) {
        respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown route")
        return
    }
    val body = receiveBoundedText(BridgeContract.MAX_COMMAND_BODY_BYTES)
    val parsed = body?.let { BridgeCommandParser.parse(route, it) }
    if (parsed !is ParsedCommand.Valid) {
        respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid command body")
        return
    }
    onCommandAccepted()
    when (val result = commandExecutor.execute(parsed.command)) {
        is CommandResult.Applied -> respond(CommandResponse(applied = true, changed = result.changed, revision = result.revision))
        CommandResult.Rejected ->
            respondError(HttpStatusCode.UnprocessableEntity, BridgeErrorCode.PLAYER_REJECTED, "The player refused the command")
        CommandResult.Unavailable ->
            respondError(HttpStatusCode.ServiceUnavailable, BridgeErrorCode.PLAYER_UNAVAILABLE, "The phone's player is not available")
        is CommandResult.QueueMismatch -> respond(
            HttpStatusCode.Conflict,
            QueueMismatchResponse(BridgeErrorCode.QUEUE_MISMATCH, "The queue changed", result.revision),
        )
        CommandResult.NotFound -> respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown track")
    }
}

/** Contract §9 `/queue/list` (since 1.10.0): body (≤ 64 KiB), then the list executor. */
internal suspend fun ApplicationCall.handleListCommand(
    listCommandExecutor: ListCommandExecutor,
    onCommandAccepted: () -> Unit,
) {
    val body = receiveBoundedText(BridgeContract.MAX_COMMAND_BODY_BYTES)
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid command body")
    onCommandAccepted()
    when (val result = listCommandExecutor.execute(body)) {
        is ListCommandResult.Applied -> respond(CommandResponse(applied = true, changed = false, revision = result.revision))
        ListCommandResult.BadRequest -> respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid command body")
        ListCommandResult.NotFound -> respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown list or track")
        ListCommandResult.Rejected ->
            respondError(HttpStatusCode.UnprocessableEntity, BridgeErrorCode.PLAYER_REJECTED, "The player refused the command")
        ListCommandResult.Unavailable ->
            respondError(HttpStatusCode.ServiceUnavailable, BridgeErrorCode.PLAYER_UNAVAILABLE, "The phone's player is not available")
    }
}
