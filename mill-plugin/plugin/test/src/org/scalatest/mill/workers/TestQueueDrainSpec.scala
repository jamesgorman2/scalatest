package org.scalatest.mill.workers

import org.scalatest.matchers.should
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.wordspec.AnyWordSpec

@FilesystemTest
final class TestQueueDrainSpec extends AnyWordSpec with should.Matchers {

  private def withFolder[A](test: os.Path => A): A = TemporaryFolder.within("test-queue-drain")(test)

  private def queue(directory: os.Path, testClasses: String*): os.Path = {
    val queue = directory / "test-classes"
    testClasses.foreach(testClass => os.write(queue / testClass, "", createFolders = true))
    queue
  }

  /** Queue a test class as a folder that holds a file. Neither Windows nor Linux deletes a folder that is not empty. */
  private def queueUndeletable(directory: os.Path, testClass: String): os.Path = {
    val classFile = directory / "test-classes" / testClass
    os.write(classFile / "held", "", createFolders = true)
    classFile
  }

  private def makeDeletable(classFile: os.Path): Unit = os.remove(classFile / "held")

  private object RefusingChecker extends os.Checker {
    def onRead(path: os.ReadablePath): Unit = throw new IllegalStateException(s"reading $path is refused")
    def onWrite(path: os.Path): Unit = throw new IllegalStateException(s"writing $path is refused")
  }

  "Draining a module" when {
    "it has one fork group" should {
      "delete each class file, leaving the queue's folder" in {
        withFolder { module =>
          val queueFolder = queue(module, "samples.A1", "samples.A2")
          new TestQueueDrain().drain(module) shouldBe true
          os.list(queueFolder) shouldBe empty
        }
      }
    }

    "it has several fork groups" should {
      "delete the class files of each" in {
        withFolder { module =>
          val queues = Seq(queue(module / "samples.A1", "samples.A1"), queue(module / "group-1-samples.B1", "samples.B1", "samples.B2"))
          new TestQueueDrain().drain(module) shouldBe true
          queues.flatMap(os.list(_)) shouldBe empty
        }
      }
    }

    "a worker takes a class just before the class's file is deleted" should {
      "count the file as gone" in {
        withFolder { module =>
          val claimed = module / "claim" / "samples.A1"
          queue(module, "samples.A1")
          val drain = new TestQueueDrain(deleteFile = { classFile =>
            os.move(classFile, claimed, createFolders = true)
            os.remove(classFile, checkExists = true)
          })
          drain.drain(module) shouldBe true
          os.exists(claimed) shouldBe true
        }
      }
    }

    "a class file cannot be deleted" should {
      "say so, and delete the others" in {
        withFolder { module =>
          val undeletable = queueUndeletable(module, "samples.A1")
          val queueFolder = queue(module, "samples.A2")
          new TestQueueDrain().drain(module) shouldBe false
          os.list(queueFolder) shouldBe Seq(undeletable)
        }
      }
    }

    "it has not laid out its queues" should {
      "find nothing to delete" in {
        withFolder { folder =>
          new TestQueueDrain().drain(folder / "core.test") shouldBe true
        }
      }
    }

    "its tests wrote a test-classes folder in their working directory" should {
      "leave that folder's files" in {
        withFolder { module =>
          val usersFolders = Seq(queue(module / "sandbox", "kept"), queue(module / "samples.A1" / "sandbox", "kept"))
          new TestQueueDrain().drain(module) shouldBe true
          usersFolders.flatMap(os.list(_)).map(_.last) shouldBe Seq("kept", "kept")
        }
      }
    }

    "the thread's filesystem checker refuses the module's directory, as on a thread of another module's task" should {
      "still delete each class file" in {
        withFolder { module =>
          val queueFolder = queue(module, "samples.A1")
          os.checker.withValue(RefusingChecker)(new TestQueueDrain().drain(module)) shouldBe true
          os.list(queueFolder) shouldBe empty
        }
      }
    }
  }

  "Draining every module" when {
    "each class file can be deleted" should {
      "drain each module, without a pause" in {
        withFolder { folder =>
          val queues = Seq(queue(folder / "core.test", "samples.A1"), queue(folder / "web.test", "samples.B1"))
          new TestQueueDrain(pause = () => fail("paused")).drainAll(Seq(folder / "core.test", folder / "web.test"))
          queues.flatMap(os.list(_)) shouldBe empty
        }
      }
    }

    "a class file can be deleted only after a pause" should {
      "delete it after that pause" in {
        withFolder { module =>
          val classFile = queueUndeletable(module, "samples.A1")
          var pauses = 0
          new TestQueueDrain(pause = { () =>
            pauses += 1
            makeDeletable(classFile)
          }).drainAll(Seq(module))
          os.exists(classFile) shouldBe false
          pauses shouldBe 1
        }
      }
    }

    "a class file can be deleted only after the last permitted pause" should {
      "delete it after that pause" in {
        withFolder { module =>
          val classFile = queueUndeletable(module, "samples.A1")
          var pauses = 0
          new TestQueueDrain(pause = { () =>
            pauses += 1
            if (pauses == TestQueueDrain.maxFurtherPasses) makeDeletable(classFile)
          }).drainAll(Seq(module))
          os.exists(classFile) shouldBe false
        }
      }
    }

    "class files of two of three modules can never be deleted" should {
      "leave them after a fixed number of pauses, and drain the other module" in {
        withFolder { folder =>
          val undeletable = Seq(queueUndeletable(folder / "core.test", "samples.A1"), queueUndeletable(folder / "web.test", "samples.B1"))
          val drained = queue(folder / "api.test", "samples.C1")
          var pauses = 0
          new TestQueueDrain(pause = () => pauses += 1).drainAll(Seq("core.test", "web.test", "api.test").map(folder / _))
          undeletable.map(os.exists(_)) shouldBe Seq(true, true)
          os.list(drained) shouldBe empty
          pauses shouldBe TestQueueDrain.maxFurtherPasses
        }
      }
    }
  }
}
