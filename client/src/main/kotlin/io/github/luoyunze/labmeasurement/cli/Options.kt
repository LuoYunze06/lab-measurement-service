package io.github.luoyunze.labmeasurement.cli

/**
 * A hand-written parser for the grammar in `docs/cli.md` §5.
 *
 * It is hand-written rather than pulled from a library for one reason: the error messages are part of
 * the contract, and a library's messages are written for developers reading logs, not for someone who
 * mistyped `--experiments`. Thirty lines of obvious code buys exact wording.
 *
 * Accepted: `--key value` and `--key=value`. Rejected: an unknown key, a key given twice, a key with
 * no value — including `--key=`, which looks given and is not.
 */
class Options private constructor(private val values: Map<String, String>) {

    fun required(name: String): String =
        values[name] ?: throw Failure.Usage("--$name is required")

    fun optional(name: String): String? = values[name]

    companion object {

        fun parse(tokens: List<String>, allowed: Set<String>): Options {
            val values = LinkedHashMap<String, String>()
            var index = 0
            while (index < tokens.size) {
                val token = tokens[index]
                if (!token.startsWith("--")) {
                    throw Failure.Usage("unexpected argument '$token'")
                }
                val body = token.substring(2)
                val split = body.indexOf('=')
                if (split >= 0) {
                    // `--key=value` carries its value in the same token, so a leading dash there is
                    // part of the value (a description may legitimately start with one).
                    val name = body.substring(0, split)
                    reject(values, allowed, name)
                    val value = body.substring(split + 1)
                    if (value.isEmpty()) throw Failure.Usage("--$name needs a value")
                    values[name] = value
                    index += 1
                } else {
                    val name = body
                    reject(values, allowed, name)
                    val value = tokens.getOrNull(index + 1)
                    // A following token that starts a new option means this one was left empty.
                    if (value == null || value.isEmpty() || value.startsWith("--")) {
                        throw Failure.Usage("--$name needs a value")
                    }
                    values[name] = value
                    index += 2
                }
            }
            return Options(values)
        }

        private fun reject(values: Map<String, String>, allowed: Set<String>, name: String) {
            if (name.isEmpty()) throw Failure.Usage("empty option name")
            if (name !in allowed) throw Failure.Usage("unknown option --$name")
            if (values.containsKey(name)) throw Failure.Usage("--$name given twice")
        }
    }
}
