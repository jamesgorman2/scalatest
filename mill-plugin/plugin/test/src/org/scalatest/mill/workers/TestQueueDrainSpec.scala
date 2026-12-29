package org.scalatest.mill.workers

import org.scalatest.matchers.should
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.wordspec.AnyWordSpec

@FilesystemTest
final class TestQueueDrainSpec extends AnyWordSpec with should.Matchers {

  private def withFolder[A](test: os.Path => A): A = TemporaryFolder.within("test-queue-drain")(test)

  private def createQueue(directory: os.Path, testClasses: String*): os.Path = {
    val queue = directory / "test-classes"
    testClasses.foreach(testClass => os.write(queue / testClass, "", createFolders = true))
    queue
  }

  /** Adds a folder as the class file, because Windows and Linux do not delete a folder that is not empty. */
  private def addUndeletableClassFile(directory: os.Path, testClass: String): os.Path = {
    val classFile = directory / "test-classes" / testClass
    os.write(classFile / "content", "", createFolders = true)
    classFile
  }

  private def makeDeletable(classFile: os.Path): Unit = os.remove(classFile / "content")

  private object DenyingChecker extends os.Checker {
    def onRead(path: os.ReadablePath): Unit = throw new IllegalStateException(s"reading $path is not allowed")
    def onWrite(path: os.Path): Unit = throw new IllegalStateException(s"writing $path is not allowed")
  }

  "Draining a module" when {
    "it has one fork group" should {
      "delete each class file, but keep the queue's folder" in {
        withFolder { module =>
          val queueFolder = createQueue(module, "samples.A1", "samples.A2")
          new TestQueueDrain().drain(module) shouldBe true
          os.list(queueFolder) shouldBe empty
        }
      }
    }

    "it has several fork groups" should {
      "delete the class files of every fork group" in {
        withFolder { module =>
          val queues = Seq(createQueue(module / "samples.A1", "samples.A1"), createQueue(module / "group-1-samples.B1", "samples.B1", "samples.B2"))
          new TestQueueDrain().drain(module) shouldBe true
          queues.flatMap(os.list(_)) shouldBe empty
        }
      }
    }

    "a worker takes a class just before the class's file is deleted" should {
      "treat the file as deleted" in {
        withFolder { module =>
          val claimed = module / "claim" / "samples.A1"
          createQueue(module, "samples.A1")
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
      "return false, and delete the other class files" in {
        withFolder { module =>
          val undeletable = addUndeletableClassFile(module, "samples.A1")
          val queueFolder = createQueue(module, "samples.A2")
          new TestQueueDrain().drain(module) shouldBe false
          os.list(queueFolder) shouldBe Seq(undeletable)
        }
      }
    }

    "it has not created its queues" should {
      "have nothing to delete" in {
        withFolder { folder =>
          new TestQueueDrain().drain(folder / "core.test") shouldBe true
        }
      }
    }

    "its tests wrote a test-classes folder in their working directory" should {
      "not delete the files in that folder" in {
        withFolder { module =>
          val usersFolders = Seq(createQueue(module / "sandbox", "kept"), createQueue(module / "samples.A1" / "sandbox", "kept"))
          new TestQueueDrain().drain(module) shouldBe true
          usersFolders.flatMap(os.list(_)).map(_.last) shouldBe Seq("kept", "kept")
        }
      }
    }

    "the thread belongs to another module's task, so its filesystem checker does not allow access to the module directory" should {
      "still delete each class file" in {
        withFolder { module =>
          val queueFolder = createQueue(module, "samples.A1")
          os.checker.withValue(DenyingChecker)(new TestQueueDrain().drain(module)) shouldBe true
          os.list(queueFolder) shouldBe empty
        }
      }
    }
  }

  "Draining every module" when {
    "each class file can be deleted" should {
      "empty every queue without a pause" in {
        withFolder { folder =>
          val queues = Seq(createQueue(folder / "core.test", "samples.A1"), createQueue(folder / "web.test", "samples.B1"))
          new TestQueueDrain(pause = () => fail("paused")).drainAll(Seq(folder / "core.test", folder / "web.test"))
          queues.flatMap(os.list(_)) shouldBe empty
        }
      }
    }

    "a class file can be deleted only after one pause" should {
      "delete it on the first retry" in {
        withFolder { module =>
          val classFile = addUndeletableClassFile(module, "samples.A1")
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

    "a class file can be deleted only on the last retry" should {
      "delete it" in {
        withFolder { module =>
          val classFile = addUndeletableClassFile(module, "samples.A1")
          var pauses = 0
          new TestQueueDrain(pause = { () =>
            pauses += 1
            if (pauses == TestQueueDrain.maxRetries) makeDeletable(classFile)
          }).drainAll(Seq(module))
          os.exists(classFile) shouldBe false
        }
      }
    }

    "two of three modules have a class file that can never be deleted" should {
      "stop after the maximum number of retries, and empty the queue of the other module" in {
        withFolder { folder =>
          val undeletable = Seq(addUndeletableClassFile(folder / "core.test", "samples.A1"), addUndeletableClassFile(folder / "web.test", "samples.B1"))
          val drained = createQueue(folder / "api.test", "samples.C1")
          var pauses = 0
          new TestQueueDrain(pause = () => pauses += 1).drainAll(Seq("core.test", "web.test", "api.test").map(folder / _))
          undeletable.map(os.exists(_)) shouldBe Seq(true, true)
          os.list(drained) shouldBe empty
          pauses shouldBe TestQueueDrain.maxRetries
        }
      }
    }
  }
}
