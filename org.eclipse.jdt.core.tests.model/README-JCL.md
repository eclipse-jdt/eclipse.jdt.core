# Building `jclMin*.jar` and `converterJclMin*.jar`: a self-study guide

## 1. What these JARs are and why they exist

JDT model, DOM, and converter tests do **not** compile against the real JDK. Instead, they use
very small, hand-written versions of the Java Class Library (JCL). This has three benefits:

* **Deterministic:** test results don't change when you upgrade the JDK on your machine.
* **Fast and small:** each JAR has only the types the tests need (`Object`, `String`,
  `Enum`, `Record`, and a few others).
* **Version-specific:** each Java release has its own JAR. For example, `jclMin21.jar` has
  `java.lang.Record` and the 21-era APIs that the tests need.

| Artifact | Used by | Contents |
|---|---|---|
| `jclMin<N>.jar` + `jclMin<N>src.zip` | Java model tests (`AbstractJavaModelTests`) | A minimal `java.base`. From version 9 onward, it includes `module-info.java`. |
| `converterJclMin<N>.jar` + `converterJclMin<N>src.zip` | DOM/AST converter tests (`ASTConverter*`) | A somewhat larger set of types that the converter tests need. These JARs aren't modular. |
| `jclMin.jar`, `jclFull1.8.jar`, `javax23api.jar` | Legacy tests and special cases | Older or auxiliary libraries. |

## 2. Where everything lives

```
eclipse.jdt.core/
├── JCL/                                  <-- SOURCES (input)
│   ├── .gitignore                        (ignores */bin/)
│   ├── jclMin1.8/src/...                 non-modular
│   ├── jclMin9 ... jclMin28/src/...      modular (contain module-info.java for java.base)
│   ├── converterJclMin1.8 ... converterJclMin28/src/...
│   └── javax23api/, javax28api/
└── org.eclipse.jdt.core.tests.model/
    ├── Build JCL Mins.launch             <-- Eclipse Ant launch config
    └── JCL/                              <-- OUTPUT (committed binaries)
        ├── build.xml                     <-- the Ant build script
        ├── jclMin<N>.jar, jclMin<N>src.zip
        └── converterJclMin<N>.jar, converterJclMin<N>src.zip
```

`build.xml` uses `jclbase = ${basedir}/../../JCL`. It reads sources from the top-level `JCL`
folder and writes the JAR and ZIP files next to itself.

## 3. How `build.xml` works

The default target is `build`, which depends on `allConverterJcls` and `allJclMins`. Each
"all" target calls a reusable worker target once per Java version with `<antcall>`.

### 3.1 `converterJclMin` (non-modular)
```xml
<javac srcdir="${jclbase}/converterJclMin${suffix}/src" destdir=".../bin"
       debuglevel="lines,source" source="${compliance}" target="${compliance}"/>
<jar .../>  <zip .../>
```
It compiles the sources at the given compliance level, packages the `bin` folder into a JAR,
and zips the `src` folder.

### 3.2 `jclMin_notModular` (only used for 1.8)
This target is like 3.1, but it uses `debuglevel="lines,vars,source"` so that the JAR keeps
local variable names. Some model tests check parameter names.

### 3.3 `jclMin_modular` (9 and later)
```xml
<compilerarg line="-Xlint:none --patch-module java.base=${jclbase}/jclMin${suffix}/src"/>
```
**This is the key idea.** The sources declare `java.lang.*` and include a `module-info.java`
for `java.base`. A normal `javac` refuses to compile `java.lang` classes outside `java.base`.
`--patch-module java.base=<src>` tells javac to treat these sources as the contents of
`java.base`. The result is a "fake" `java.base` module.

### 3.4 `jclMin_modular2` (reusing sources for a newer version)
When the library surface hasn't changed between releases, no new source folder is created.
Instead, the older sources are compiled at the newer compliance level:
```xml
<antcall target="jclMin_modular2">
    <param name="src_suffix" value="23"/>   <!-- read JCL/jclMin23/src -->
    <param name="compliance" value="26"/>   <!-- compile with -source/-target 26 -->
    <param name="jar_suffix" value="26"/>   <!-- ignored: the output name comes from compliance -->
</antcall>
```
This gives class files with the new major version without duplicating the sources.

### 3.5 `javax28api`
This is a standalone target. It isn't part of `build`, so you must run it explicitly.

## 4. Running the build

### Option A: from Eclipse (recommended)
1. Import `org.eclipse.jdt.core.tests.model`.
2. Make sure you have a JRE whose version is **at least the highest compliance level in
   `build.xml`**. The launch config pins `JavaSE-26`. Configure it in *Preferences > Java >
   Installed JREs > Execution Environments*.
3. Right-click **`Build JCL Mins.launch`** and choose **Run As > Build JCL Mins**.
4. The launch refreshes `org.eclipse.jdt.core.tests.model/JCL` when it finishes.

### Option B: command line
```bat
cd eclipse.jdt.core\org.eclipse.jdt.core.tests.model\JCL
set JAVA_HOME=C:\path\to\jdk-26
ant                      :: everything
ant allJclMins           :: only jclMin*
ant converterJclMin -Dcompliance=21 -Dsuffix=21    :: a single jar
ant jclMin_modular  -Dcompliance=22 -Dsuffix=22
ant javax28api
```
> Tip: build **only the version you changed**. Rebuilding every JAR produces binary diffs in
> files you didn't touch, which makes the commit noisy.

## 5. Typical task: adding support for a new Java version (example: N = 29)

1. **Create the sources** (only if the API surface changed):
   * Copy `JCL/jclMin28` to `JCL/jclMin29`, then add or update the types that the new tests
     need, such as new `java.lang` classes, annotations, or methods.
   * Copy `JCL/converterJclMin28` to `JCL/converterJclMin29` if the converter tests need it.
   * Keep the sources *minimal*. Use stub bodies such as `return null;` or `throw new
     RuntimeException();`. Add only what the tests reference.
2. **Edit `build.xml`:**
   * Add an `<antcall target="converterJclMin">` with `compliance` and `suffix` set to `29`.
   * Add an `<antcall target="jclMin_modular">`, or use `jclMin_modular2` if you're reusing
     older sources.
3. **Build** with a JDK of version 29 or later (see section 4).
4. **Wire the JAR into the tests.** In `AbstractJavaModelTests.setUpJCLClasspathVariables`,
   add a branch like the existing ones:
   ```java
   } else if ("29".equals(compliance)) {
       if (JavaCore.getClasspathVariable("JCL_29_LIB") == null) {
           setupExternalJCL("jclMin29");
           JavaCore.setClasspathVariables(
               new String[] {"JCL_29_LIB", "JCL_29_SRC", "JCL_SRCROOT"},
               new IPath[] {getExternalJCLPath("29"), getExternalJCLSourcePath("29"), getExternalJCLRootSourcePath()},
               null);
       }
   }
   ```
   Also update the converter test setup (`ConverterTestSetup` / `CONVERTER_JCL<N>_LIB`) and
   any `createJavaProject(..., "29")` helpers that map a compliance level to a library.
5. **Commit** the new source folders, the updated `build.xml`, and the generated
   `*.jar` and `*src.zip` files. `bin/` folders are git-ignored.

## 6. Verifying the result
* `jar tf jclMin29.jar` should list `module-info.class` and `java/lang/Object.class`.
* `javap -v -cp jclMin29.jar java.lang.Object | findstr major` should show the expected
  class-file major version. For Java N, that's 44 + N, so Java 29 gives 73.
* Run a model test that uses the new compliance level. At startup, the test prints
  `Classpath variable 'JCL_29_LIB', path: ..., file size: ...`.

## 7. Gotchas and known quirks (based on the current repo state)
* **`build.xml` vs. the sources and committed files (re-checked against the current repo):**
  * `converterJclMin` now writes `converterJclMin${suffix}.jar` and `...src.zip`. The
    `converterJclMin2` target (parameters `source`, `compliance`, `suffix`) compiles an older
    source folder at a newer compliance. It is used for 27 and 28, which read
    `converterJclMin26/src`. The `converterJclMin27/28` source folders are therefore unused
    by `build.xml`.
  * `allConverterJcls` has no entry for 26, although `converterJclMin26/` and
    `converterJclMin26.jar` exist.
  * `converterJclMin24` and `converterJclMin25` have sources and build entries, but no
    `converterJclMin24/25.jar` is committed.
  * `allJclMins` has no entry for 23, although `jclMin23/` and `jclMin23.jar` exist.
    23 is only used as the source for `jclMin_modular2`.
  * `jclMin26`, `jclMin27` and `jclMin28` are built by `jclMin_modular2` from the `jclMin23`
    sources. The `jclMin26/27/28` source folders are not used by `build.xml`. Keep them in
    sync with `jclMin23`, or change the entries to use them.
  * `jclMin24.jar` and `jclMin25.jar` are committed, but there are no source folders or
    `allJclMins` entries for them.
  * `jclMin_modular2` names its output from `compliance`. The `jar_suffix` parameter
    passed for 26 is ignored.
  * The standalone target is `javax28api` (compiled with 25). There is no `javax23api`
    target, although `javax23api.jar` and its source folder exist. Where this guide
    mentions `javax23api` (sections 3.5 and 4), use `javax28api`.
* **Gaps:** there is no `jclMin` source folder for 15, 18, 19, 20, 24 or 25, and no
  `converterJclMin` source folder for 20. `jclMin15/18/19/20` have no JAR either, so tests
  for those levels reuse a nearby JAR. `jclMin24.jar` and `jclMin25.jar` are committed
  without sources or build entries, so they can't be rebuilt from this repo.
* **JDK version:** `javac` can't emit a `-target` newer than itself. Build with the newest
  JDK you need.
* **`--patch-module` errors:** if you see "package exists in another module", the
  `--patch-module` argument is missing. This applies to version 9 and later only.
* **Debug info:** `jclMin` JARs keep `vars` and the converter JARs don't. Don't change this
  casually. Tests compare parameter names and source mappings.
* `JCL/.gitignore` ignores `*/bin/`. Never commit the compiled class folders.

## 8. Suggested hands-on exercises for KT attendees
1. Rebuild only `jclMin22.jar` and confirm with `git status` that only that JAR and its ZIP
   changed.
2. Add a dummy method to `JCL/jclMin23/src/java/lang/Object.java`, rebuild with
   `jclMin_modular2` for 26, and inspect the method with `javap`.
3. Remove `--patch-module` temporarily and look at the compiler error to understand why the
   argument is needed.
4. Trace in the debugger how `setupExternalJCL("jclMinNN")` copies the JAR to the external
   JCL location and how `JCL_NN_LIB` ends up on a test project's classpath.