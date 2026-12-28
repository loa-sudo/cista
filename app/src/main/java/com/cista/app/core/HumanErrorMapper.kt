package com.cista.app.core

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class HumanError(
    val title: String,
    val message: String,
    val suggestion: String
)

class TelegramApiException(
    val errorCode: Int,
    val description: String,
    val retryAfterSeconds: Int? = null
) : Exception("Telegram API $errorCode: $description")

object HumanErrorMapper {

    fun map(throwable: Throwable): HumanError {
        return when (throwable) {
            is TelegramApiException -> mapTelegramError(throwable)
            is UnknownHostException -> HumanError(
                title = "Sin conexión a internet",
                message = "No pudimos comunicarnos con Telegram.",
                suggestion = "Revisa tu Wi-Fi o datos móviles e inténtalo de nuevo."
            )
            is SocketTimeoutException -> HumanError(
                title = "Conexión lenta",
                message = "Telegram tardó demasiado en responder.",
                suggestion = "Espera unos segundos y reanuda el lote; tu progreso anterior está a salvo."
            )
            is IOException -> HumanError(
                title = "Error de lectura o red",
                message = throwable.localizedMessage ?: "No se pudo leer o transferir el archivo.",
                suggestion = "Verifica que el archivo siga existiendo en tu teléfono y que tengas conexión estable."
            )
            else -> HumanError(
                title = "Ocurrió un problema inesperado",
                message = throwable.localizedMessage ?: "No se pudo completar la operación.",
                suggestion = "Inténtalo nuevamente o revisa la conexión del bot en Ajustes."
            )
        }
    }

    private fun mapTelegramError(ex: TelegramApiException): HumanError {
        val desc = ex.description.lowercase()
        return when {
            ex.errorCode == 401 || desc.contains("unauthorized") -> HumanError(
                title = "Token del bot inválido",
                message = "Telegram rechazó el token configurado.",
                suggestion = "Copia el token completo que te dio @BotFather (incluye números, dos puntos y letras) y pégalo nuevamente."
            )
            ex.errorCode == 429 -> {
                val secs = ex.retryAfterSeconds ?: 15
                HumanError(
                    title = "Pausa preventiva de Telegram",
                    message = "Telegram pidió esperar $secs segundos antes de enviar más archivos.",
                    suggestion = "Cista. reanudará automáticamente al terminar la espera."
                )
            }
            ex.errorCode == 413 || desc.contains("file is too big") -> HumanError(
                title = "Archivo demasiado grande para un solo envío",
                message = "Telegram limitó el tamaño directo de este archivo.",
                suggestion = "Cista. lo dividirá automáticamente en partes de 19 MB para respaldarlo y reensamblarlo sin pérdida."
            )
            desc.contains("chat not found") -> HumanError(
                title = "Canal o grupo no encontrado",
                message = "El bot no puede ver el canal o grupo indicado.",
                suggestion = "Asegúrate de haber añadido el bot como administrador al canal o grupo y vuelve a usar 'Detectar automáticamente'."
            )
            ex.errorCode == 403 || desc.contains("not enough rights") || desc.contains("kicked") -> HumanError(
                title = "Faltan permisos del bot",
                message = "El bot no tiene permisos suficientes en el canal o grupo.",
                suggestion = "Abre los ajustes del canal/grupo en Telegram y activa 'Publicar mensajes', 'Fijar mensajes' y 'Eliminar mensajes' para tu bot."
            )
            desc.contains("message thread not found") -> HumanError(
                title = "Tema (Topic) no disponible",
                message = "El tema seleccionado ya no existe en el grupo.",
                suggestion = "Elige otro tema o vuelve al hilo General desde Ajustes."
            )
            else -> HumanError(
                title = "Telegram devolvió un aviso (${ex.errorCode})",
                message = ex.description,
                suggestion = "Pulsa 'Probar conexión' en Ajustes para verificar el estado del bot y del canal."
            )
        }
    }
}
