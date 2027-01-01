package mill.scalatest

import mill.api.Logger
import mill.internal.PrefixLogger
import org.scalatest.matchers.should
import org.scalatest.mill.OpensMillsConsoles
import org.scalatest.mill.Terminal
import org.scalatest.wordspec.AnyWordSpec

final class LivePromptSpec extends AnyWordSpec with should.Matchers with OpensMillsConsoles {

  private class PromptWithTicker extends Logger.Prompt.NoOp {
    override def enableTicker: Boolean = true
  }

  "The live prompt" should {
    "be drawn on a terminal that reports a width of 0" in {
      LivePrompt.isDrawnBy(openConsole(Terminal.live.copy(size = Some((0, 0)))).log) shouldBe true
    }

    "count as not drawn" when {
      "Mill's console logger cannot say if the terminal's width is known" in {
        LivePrompt.isDrawnBy(PrefixLogger(new ScalatestCommandLog(new PromptWithTicker), Seq("1"))) shouldBe false
      }

      "Mill's logger does not have a method that this release of the plugin calls" in {
        val prompt = new PromptWithTicker {
          override def enableTicker: Boolean = throw new NoSuchMethodError("enableTicker")
        }
        LivePrompt.isDrawnBy(new ScalatestCommandLog(prompt)) shouldBe false
      }
    }
  }
}
