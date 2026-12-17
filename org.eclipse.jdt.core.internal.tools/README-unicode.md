# Supporting a new Unicode version in the ECJ scanner

The ECJ scanner decides which characters may start or be part of a Java identifier using
bit-set tables stored as `.rsc` resource files. There is one folder of tables per Unicode
version, and the tables are selected by compliance level. When a new Java release moves to a
newer Unicode version, regenerate the tables with the two tools in this bundle:

* `org.eclipse.jdt.core.internal.tools.unicode.GenerateIdentifierStartResources` produces the `start*.rsc` files.
* `org.eclipse.jdt.core.internal.tools.unicode.GenerateIdentifierPartResources` produces the `part*.rsc` files.

Both are thin `main` wrappers around `UnicodeResourceGenerator`. The generator reads the
Unicode Character Database (UCD) in XML form, builds the identifier start or part property
table, and writes it out as `.rsc` files.

## Assumption: one Eclipse workspace

This guide assumes that the following projects from `eclipse.jdt.core` are imported into the
**same Eclipse workspace**:

| Project | Role |
|---|---|
| `org.eclipse.jdt.core.internal.tools` | Contains the two `GenerateIdentifier*Resources` tools |
| `org.eclipse.jdt.core.compiler.batch` | Contains the Eclipse compiler (`ScannerHelper`, the `unicode*` resource folders) |
| `org.eclipse.jdt.core.tests.compiler` | Contains the `Unicode*Test` regression tests |

Because they share a workspace, the tools can write the generated files straight into the
compiler project, with no copying between folders. If your projects are not in one workspace,
generate into any folder and copy the files by hand in step 5.

The paths below are relative to the workspace projects. Compiler sources live in
`org.eclipse.jdt.core.compiler.batch/src/org/eclipse/jdt/internal/compiler/parser/`,
referred to below as `<parser>`.

## 1. Find out which Unicode version the new Java release uses

Check the `java.lang.Character` Javadoc of the JDK you target. It names the supported Unicode
version, for example "Unicode 17.0". Use exactly that UCD release.

## 2. Download the UCD

1. Open <https://www.unicode.org/Public/> and select the folder for the Unicode version, for
   example `17.0.0`.
2. Open `ucdxml` and download `ucd.all.flat.zip`.
3. Unzip it anywhere outside the workspace, for example `c:/unicode17/`. This gives
   `ucd.all.flat.xml`. Don't put this large file inside a project.

## 3. Create the target folder in the compiler project

In `org.eclipse.jdt.core.compiler.batch`, create a new folder named after the Unicode version
under `<parser>`, for example `unicode18` (or `unicode17_1` for a point release). Use the same
naming style as the existing folders (see section 8).

In the Package Explorer: right-click the `org.eclipse.jdt.internal.compiler.parser` package,
choose *New > Folder*, and enter the name. It must be a plain folder. Don't use *New >
Package*, because the name must not be turned into a Java package.

## 4. Run the generators

Both tools take the same three arguments:

| # | Argument | Example |
|---|---|---|
| 1 | Unicode version, a decimal number | `18.0` |
| 2 | Path to `ucd.all.flat.xml` | `c:/unicode18/ucd.all.flat.xml` |
| 3 | Output folder for the `.rsc` files | `${workspace_loc:/org.eclipse.jdt.core.compiler.batch/src/org/eclipse/jdt/internal/compiler/parser/unicode18}` |

Use the **same output folder** for both tools so that the start and part files end up
together. The `${workspace_loc:...}` variable resolves to the folder from step 3 on disk. You
can also type the absolute path instead.

### From Eclipse (recommended)
1. In `org.eclipse.jdt.core.internal.tools`, open
   `src/org/eclipse/jdt/core/internal/tools/unicode/GenerateIdentifierStartResources.java`.
2. Choose *Run > Run Configurations...*, create a new *Java Application* for that class, and
   enter the three arguments on the *Arguments* tab under *Program arguments*. Click *Run*.
   (Running it without arguments only prints the usage message.)
3. Do the same for `GenerateIdentifierPartResources.java` with the same three arguments.
4. Select the compiler project and press F5 (*Refresh*) so that Eclipse sees the new files.

### From the command line
The workspace project is already compiled into its `bin/` folder, so you can also run:

```bat
cd org.eclipse.jdt.core.internal.tools
java -cp bin org.eclipse.jdt.core.internal.tools.unicode.GenerateIdentifierStartResources 18.0 c:/unicode18/ucd.all.flat.xml ../org.eclipse.jdt.core.compiler.batch/src/org/eclipse/jdt/internal/compiler/parser/unicode18
java -cp bin org.eclipse.jdt.core.internal.tools.unicode.GenerateIdentifierPartResources  18.0 c:/unicode18/ucd.all.flat.xml ../org.eclipse.jdt.core.compiler.batch/src/org/eclipse/jdt/internal/compiler/parser/unicode18
```

### Things to watch
* With the wrong number of arguments, or a first argument that isn't a number, the tool
  prints a message to the console (stderr) and exits without generating anything. If nothing
  is produced, read the console first.
* A "Generation failed" message means the XML could not be processed. Check the path, and
  that the file is the *flat* UCD (`ucd.all.flat.xml`).

## 5. Check the generated files

The new folder should contain the same set of files as the most recent existing folder, for
example `<parser>/unicode17/`:

```
start0.rsc start1.rsc start2.rsc start3.rsc
part0.rsc  part1.rsc  part2.rsc  part3.rsc  part14.rsc
```

If a file is missing, or the sizes differ greatly from the previous version, something went
wrong. Compare the new folder with the previous one before continuing. `ScannerHelper` reads
each file as 1024 `long` values, so each is 8 KB.

> If you generated outside the workspace, copy the `.rsc` files into the folder from step 3
> now.

## 6. Wire the tables into `ScannerHelper`

Edit `<parser>/ScannerHelper.java` in `org.eclipse.jdt.core.compiler.batch`:

* Add a static field next to the others. The suffix is the first Java version that uses the
  table:
  ```java
  private static long[][][] Tables27;
  ```
* Add an initializer. Use `initializeTables13andPlus`, because Unicode 13 and later need the
  extra `start3`/`part3` planes:
  ```java
  static void initializeTableJava27() {
      Tables27 = initializeTables13andPlus("unicode18"); //$NON-NLS-1$
  }
  ```
* In **both** `isJavaIdentifierPart(long, int)` and `isJavaIdentifierStart(long, int)`:
  the final `else` currently handles the newest table (Java 26, Unicode 17). Turn it into an
  `else if` bounded by the last Java version that still uses that table, and add a new final
  `else` for the new table:
  ```java
  } else if (complianceLevel <= ClassFileConstants.JDK26) {
      // java 26 supports Unicode 17
      ... existing Tables26 code ...
  } else {
      // java 27 supports Unicode 18
      if (Tables27 == null) {
          initializeTableJava27();
      }
      return isJavaIdentifierPart0(codePoint, Tables27, true);   // isJavaIdentifierStart0 in the Start method
  }
  ```
* If Java skips a Unicode version (for example 24 and 25 both use Unicode 16), don't add a
  table. Raise the upper bound of the existing branch instead.
* The `ClassFileConstants.JDKnn` constant you reference must exist. If it doesn't, ECJ does
  not support that Java version yet.

**Packaging needs no change.** `build.properties` in the compiler project has
`source.. = src/`, so everything under `src/`, including the new `.rsc` folder, is packaged
automatically. Because the bundle is in your workspace, the new resources are on the classpath
as soon as Eclipse has refreshed and rebuilt the project.

## 7. Test

* In `org.eclipse.jdt.core.tests.compiler`, add a regression test for the new version,
  modelled on the latest one (`Unicode17Test`). The existing tests are in
  `src/org/eclipse/jdt/core/tests/compiler/unicode/`:
  `Unicode1_8Test`, `Unicode9Test`, `Unicode10Test`, ... `Unicode17Test`. Copy the newest
  one, rename it, and replace the code points.
* Pick the code points from `ucd.all.flat.xml`. Search for entries whose `age` attribute
  equals the new Unicode version (for example `age="18.0"`) and that have the identifier
  start or part property. The test must accept them at the new compliance level and reject
  them at the previous one.
* Run the whole `unicode` test package, then the other scanner tests in
  `org.eclipse.jdt.core.tests.compiler`. They run against the workspace project directly, so
  no build step is needed.
* Wire this new test in org.eclipse.jdt.core.tests.compiler.regression.TestAll under appropriate level (eg: Unicode18.class under 28)

## 8. Existing tables, for reference

| Folder | Unicode | Used for Java |
|---|---|---|
| `unicode6_2` | 6.2 | 8 and below |
| `unicode8` | 8 | 9, 10 |
| `unicode10` | 10 | 11 |
| `unicode11` | 11 | 12 |
| `unicode12_1` | 12.1 | 13, 14 |
| `unicode13` | 13 | 15 to 18 |
| `unicode14` | 14 | 19 |
| `unicode15` | 15 | 20, 21 |
| `unicode15_1` | 15.1 | 22, 23 |
| `unicode16` | 16 | 24, 25 |
| `unicode17` | 17 | 26 and above |

`unicode6` and `unicode7` also exist as folders, but `ScannerHelper` no longer references them.
