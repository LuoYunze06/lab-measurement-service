package io.github.luoyunze.labmeasurement.domain

import java.time.Instant
import java.util.UUID

/**
 * An experiment: the thing readings belong to.
 *
 * The name is not unique, and that is in the contract rather than an omission — §5.1 explains that the id
 * is the identity, and refusing a repeated name would make re-running the same setup fail for a reason
 * that has nothing to do with the data.
 */
data class Experiment(
    val id: ExperimentId,
    val name: String,
    val description: String?,
    val createdAt: Instant,
) {

    fun toDto(): ExperimentDto = ExperimentDto(
        id = id.value,
        name = name,
        description = description,
        createdAt = createdAt,
    )

    companion object {

        /** §4: `name` is 1–120 characters. */
        const val MAX_NAME_LENGTH: Int = 120

        /** §4: `description` is at most 500 characters, and may be absent. */
        const val MAX_DESCRIPTION_LENGTH: Int = 500

        fun create(
            name: String?,
            description: String? = null,
            now: Instant = Instant.now(),
        ): Outcome<DomainError, Experiment> {
            val validName = name
                ?: return Outcome.Failure(DomainError.Validation("name", "name is required"))
            nameProblem(validName)?.let { return Outcome.Failure(it) }
            descriptionProblem(description)?.let { return Outcome.Failure(it) }

            return Outcome.Success(
                Experiment(
                    id = ExperimentId(UUID.randomUUID().toString()),
                    name = validName,
                    description = description,
                    createdAt = now,
                ),
            )
        }

        private fun nameProblem(name: String): DomainError? {
            if (name != name.trim()) {
                return DomainError.Validation("name", "name must not start or end with whitespace")
            }
            return if (name.isEmpty() || name.length > MAX_NAME_LENGTH) {
                DomainError.Validation("name", "name must be 1-$MAX_NAME_LENGTH characters")
            } else {
                null
            }
        }

        private fun descriptionProblem(description: String?): DomainError? =
            if (description != null && description.length > MAX_DESCRIPTION_LENGTH) {
                DomainError.Validation("description", "description must be at most $MAX_DESCRIPTION_LENGTH characters")
            } else {
                null
            }
    }
}
