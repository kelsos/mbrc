package mbrc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class SarifTest {
  private fun report(rules: String, results: String, artifacts: String = "") = Json.parseToJsonElement(
    """
    {
      "version": "2.1.0",
      "runs": [{
        "tool": {"driver": {"name": "detekt", "rules": [$rules]}},
        "artifacts": [$artifacts],
        "results": [$results]
      }]
    }
    """
  ).jsonObject

  private fun merge(vararg reports: JsonObject) =
    mergeSarif(reports.toList()).getValue("runs").jsonArray.single().jsonObject

  @Test
  fun unionsRulesAndRemapsResultIndices() {
    val first = report(
      """{"id":"A","defaultConfiguration":{"enabled":false}}""",
      """{"ruleId":"A","ruleIndex":0}"""
    )
    val second = report(
      """{"id":"B","name":"Locale"},{"id":"A","defaultConfiguration":{"enabled":true}}""",
      """{"ruleId":"B","ruleIndex":0},{"ruleId":"A","ruleIndex":1},{"ruleId":"B"}"""
    )
    val run = merge(first, second)
    val rules = run.getValue("tool").jsonObject.getValue("driver").jsonObject.getValue("rules").jsonArray
    assertEquals(2, rules.size)
    assertEquals("""{"enabled":true}""", rules[0].jsonObject["defaultConfiguration"].toString())
    assertEquals("""{"id":"B","name":"Locale"}""", rules[1].toString())
    assertEquals(
      """[{"ruleId":"A","ruleIndex":0},{"ruleId":"B","ruleIndex":1},{"ruleId":"A","ruleIndex":0},{"ruleId":"B"}]""",
      run["results"].toString()
    )
  }

  @Test
  fun remapsDescriptorReferencesAcrossRuns() {
    val first = report("""{"id":"A"}""", "")
    val second = report("""{"id":"B"}""", """{"rule":{"id":"B","index":0}}""")
    val runs = listOf(first, second).flatMap { it.getValue("runs").jsonArray }
    val combined = JsonObject(first + ("runs" to kotlinx.serialization.json.JsonArray(runs)))
    assertEquals(
      """[{"rule":{"id":"B","index":1}}]""",
      merge(combined)["results"].toString()
    )
  }

  @Test
  fun offsetsNestedArtifactReferencesWithoutChangingUnrelatedIndices() {
    val first = report("", "", """{"location":{"uri":"a.kt"}}""")
    val second = report(
      "",
      """{"ruleIndex":-1,"relatedLocations":[{"physicalLocation":{"artifactLocation":{"index":0}}}]}""",
      """{"location":{"uri":"b.kt"}}"""
    )
    val run = merge(first, second)
    assertEquals(2, run.getValue("artifacts").jsonArray.size)
    assertEquals(
      """[{"ruleIndex":-1,"relatedLocations":[{"physicalLocation":{"artifactLocation":{"index":1}}}]}]""",
      run["results"].toString()
    )
  }

  @Test
  fun rejectsInvalidRuleReferences() {
    assertFailsWith<IllegalStateException> { merge(report("", """{"ruleIndex":0}""")) }
    assertFailsWith<IllegalArgumentException> {
      merge(report("""{"id":"A"}""", """{"ruleId":"B","ruleIndex":0}"""))
    }
  }
}
