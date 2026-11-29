package org.scalatest.consolidation

/**
 * A sink for one JSON output, with the filtering characters of the output argument that names it.
 *
 * @param write receives the JSON output once, from [[Consolidation#end]]
 * @param filteringCharacters the filtering characters of the output argument, carried with the sink and not applied to
 *                            its output
 */
final class JsonOutputSink(val write: JsonOutput => Unit, val filteringCharacters: Set[FilteringCharacter] = Set.empty)
