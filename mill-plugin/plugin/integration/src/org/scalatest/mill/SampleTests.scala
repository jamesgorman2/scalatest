package org.scalatest.mill

final case class SampleTestSource(name: String) {

  private def declaration: String = s"""test("$name") """

  def withEmptyBody: String = declaration + "{}"

  def withBody(body: String): String = declaration + s"{ $body }"

  def failing: String = withBody("""fail("fails as the scenario asks")""")
}

enum SampleTest(val source: SampleTestSource) {
  case Fast extends SampleTest(SampleTestSource("fast"))
  case Slow extends SampleTest(SampleTestSource("slow"))
}
