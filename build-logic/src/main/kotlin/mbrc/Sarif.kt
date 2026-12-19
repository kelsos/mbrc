package mbrc

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))

private fun JsonObject.items(key: String) = get(key)?.jsonArray.orEmpty()

private fun JsonObject.enabled() =
  get("defaultConfiguration")?.jsonObject?.get("enabled")?.jsonPrimitive?.booleanOrNull != false

/** Merge runs from the same analyzer. Rule and artifact indices are local to each input run. */
internal fun mergeSarif(reports: List<JsonObject>): JsonObject {
  val runs = reports.flatMap { it.items("runs") }.map { it.jsonObject }
  require(runs.isNotEmpty()) { "No SARIF runs found" }
  val tool = runs.first().getValue("tool").jsonObject
  val driver = tool.getValue("driver").jsonObject
  val rules = mutableListOf<JsonObject>()
  val indices = mutableMapOf<String, Int>()
  val artifacts = mutableListOf<JsonElement>()
  val results = mutableListOf<JsonElement>()
  val bases = mutableMapOf<String, JsonElement>()

  for (run in runs) {
    val source = run.getValue("tool").jsonObject.getValue("driver").jsonObject
    require(source["name"] == driver["name"]) { "Cannot merge different SARIF drivers" }
    for ((id, base) in run["originalUriBaseIds"]?.jsonObject.orEmpty()) {
      val previous = bases.put(id, base)
      require(previous == null || previous == base) { "Conflicting SARIF URI base $id" }
    }
    val localIndices = source.items("rules").map { entry ->
      val rule = entry.jsonObject
      val id = rule.getValue("id").jsonPrimitive.content
      val index = indices.getOrPut(id) {
        rules.add(rule)
        rules.lastIndex
      }
      val existing = rules[index]
      if (existing != rule) {
        // The syntax-only test report can mark a production rule disabled.
        rules[index] = if (!existing.enabled() && rule.enabled()) {
          JsonObject(existing + rule)
        } else {
          JsonObject(rule + existing)
        }
      }
      index
    }

    val offset = artifacts.size
    artifacts.addAll(run.items("artifacts"))
    for (entry in run.items("results")) {
      val result = entry.jsonObject
      val reference = result["rule"]?.jsonObject
      var adjusted = result.remapRule("ruleIndex", "ruleId", localIndices, rules)
      if (reference != null && "toolComponent" !in reference) {
        adjusted = adjusted.with("rule", reference.remapRule("index", "id", localIndices, rules))
      }
      results.add(if (offset == 0) adjusted else adjusted.shiftArtifactIndices(offset))
    }
  }

  val mergedDriver = driver.with("rules", JsonArray(rules))
  val run = mutableMapOf<String, JsonElement>(
    "tool" to tool.with("driver", mergedDriver),
    "results" to JsonArray(results)
  )
  if (artifacts.isNotEmpty()) run["artifacts"] = JsonArray(artifacts)
  if (bases.isNotEmpty()) run["originalUriBaseIds"] = JsonObject(bases)
  return reports.first().with("runs", JsonArray(listOf(JsonObject(run))))
}

private fun JsonObject.remapRule(
  indexKey: String,
  idKey: String,
  localIndices: List<Int>,
  rules: List<JsonObject>
): JsonObject {
  val index = get(indexKey)?.jsonPrimitive?.int ?: return this
  if (index == -1) return this
  val mapped = localIndices.getOrNull(index) ?: error("Unknown SARIF rule index $index")
  require(get(idKey) == null || get(idKey) == rules[mapped]["id"]) {
    "SARIF rule ID does not match index $index"
  }
  return with(indexKey, JsonPrimitive(mapped))
}

private fun JsonElement.shiftArtifactIndices(offset: Int): JsonElement = when (this) {
  is JsonArray -> JsonArray(map { it.shiftArtifactIndices(offset) })
  is JsonObject -> JsonObject(mapValues { (key, value) ->
    if (key == "artifactLocation" || key == "analysisTarget") {
      val location = value.jsonObject
      val index = location["index"]?.jsonPrimitive?.int
      if (index == null || index < 0) location else location.with("index", JsonPrimitive(index + offset))
    } else {
      value.shiftArtifactIndices(offset)
    }
  })
  else -> this
}
