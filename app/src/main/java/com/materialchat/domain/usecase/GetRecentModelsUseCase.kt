package com.materialchat.domain.usecase

import com.materialchat.domain.repository.ConversationRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * The names of the models that answered last, newest first. Every model list puts them at its top
 * with [com.materialchat.domain.util.splitByRecentUse]. The order is a nicety: when it cannot be
 * read, lists simply keep their usual one.
 */
class GetRecentModelsUseCase @Inject constructor(
    private val conversationRepository: ConversationRepository
) {
    suspend operator fun invoke(): List<String> = try {
        conversationRepository.getRecentModelNames()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
}
