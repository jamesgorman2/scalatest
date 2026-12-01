package org.scalatest.mill

enum SampleSuite {
  case Alpha1
  case Beta1
}

enum SampleTag {
  case Fast
}

final case class SampleTestSource(name: String, tag: Option[SampleTag]) {

  private def declaration: String = s"""test("$name"${tag.map(", " + _).getOrElse("")}) """

  def withEmptyBody: String = declaration + "{}"

  def withBody(body: String): String = declaration + s"{ $body }"

  def failing: String = withBody("""fail("fails as the scenario asks")""")

  // The several-modules fixture's suites tag none of their tests.
  def untagged: SampleTestSource = copy(tag = None)
}

enum SampleTest(val source: SampleTestSource) {
  case Fast extends SampleTest(SampleTestSource("fast", Some(SampleTag.Fast)))
  case Slow extends SampleTest(SampleTestSource("slow", None))
}
