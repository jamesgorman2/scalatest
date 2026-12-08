---
kind: scala-language
description: Where Scala 3 language features, such as opaque types, inline methods and overload resolution, behave otherwise than their rules suggest. Read before declaring an opaque type or an inline or overloaded method.
---

<learning>
date: 2026-12-09
---
A top-level opaque type is transparent everywhere in the file that declares it, not only in its companion object. In another type's companion object in that file, the compiler sees an `opaque type Name = String` as `String`.

Member selection then picks the underlying type's members ahead of the opaque type's own extensions. With `extension (name: Name) def value: String`, the call `name.value` resolves to `String`'s private field `value`, and compilation fails with `method value in class String cannot be accessed as a member of (name : Name)`.

Declare an opaque type in a file of its own, or in a file where nothing outside its companion object uses it. Code in other files then sees it as opaque, and its extensions resolve.
</learning>
