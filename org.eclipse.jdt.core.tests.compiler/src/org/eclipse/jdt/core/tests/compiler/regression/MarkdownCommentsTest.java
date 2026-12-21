/*******************************************************************************
 * Copyright (c) 2024, 2026 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler.regression;

import java.util.Map;
import junit.framework.Test;
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions;

@SuppressWarnings({ "unchecked", "rawtypes" })
public class MarkdownCommentsTest extends JavadocTest {

	private static final JavacTestOptions JAVAC_TEST_OPTIONS = new JavacTestOptions(" -source 23 -Xdoclint");
	private static final String[] VMARGS = new String[] {};

	String docCommentSupport;
	String reportInvalidJavadoc;
	String reportMissingJavadocDescription;
	String reportInvalidJavadocVisibility;
	String reportMissingJavadocTags;
	String reportMissingJavadocComments;
	String reportMissingJavadocCommentsVisibility;
	String reportDeprecation;
	String processAnnotations = null;
	String reportJavadocDeprecation = null;

	public MarkdownCommentsTest(String name) {
		super(name);
	}

	// Use this static initializer to specify subset for tests
	// All specified tests which does not belong to the class are skipped...
	static {
//		TESTS_NAMES = new String[] {"test018"};
	}

	public static Test suite() {
		return buildMinimalComplianceTestSuite(MarkdownCommentsTest.class, F_23);
	}

	@Override
	protected Map getCompilerOptions() {
		Map options = super.getCompilerOptions();
		options.put(CompilerOptions.OPTION_DocCommentSupport, this.docCommentSupport);
		options.put(CompilerOptions.OPTION_ReportInvalidJavadoc, this.reportInvalidJavadoc);
		options.put(CompilerOptions.OPTION_ReportUnusedImport, CompilerOptions.ERROR);
		if (!CompilerOptions.IGNORE.equals(this.reportInvalidJavadoc)) {
			options.put(CompilerOptions.OPTION_ReportInvalidJavadocTagsVisibility, this.reportInvalidJavadocVisibility);
		}
		if (this.reportJavadocDeprecation != null) {
			options.put(CompilerOptions.OPTION_ReportInvalidJavadocTagsDeprecatedRef, this.reportJavadocDeprecation);
		}
		if (this.reportMissingJavadocComments != null) {
			options.put(CompilerOptions.OPTION_ReportMissingJavadocComments, this.reportMissingJavadocComments);
			options.put(CompilerOptions.OPTION_ReportMissingJavadocCommentsOverriding, CompilerOptions.ENABLED);
			if (this.reportMissingJavadocCommentsVisibility != null) {
				options.put(CompilerOptions.OPTION_ReportMissingJavadocCommentsVisibility,
						this.reportMissingJavadocCommentsVisibility);
			}
		} else {
			options.put(CompilerOptions.OPTION_ReportMissingJavadocComments, this.reportInvalidJavadoc);
		}
		if (this.reportMissingJavadocTags != null) {
			options.put(CompilerOptions.OPTION_ReportMissingJavadocTags, this.reportMissingJavadocTags);
			options.put(CompilerOptions.OPTION_ReportMissingJavadocTagsOverriding, CompilerOptions.ENABLED);
		} else {
			options.put(CompilerOptions.OPTION_ReportMissingJavadocTags, this.reportInvalidJavadoc);
		}
		if (this.reportMissingJavadocDescription != null) {
			options.put(CompilerOptions.OPTION_ReportMissingJavadocTagDescription,
					this.reportMissingJavadocDescription);
		}
		if (this.processAnnotations != null) {
			options.put(CompilerOptions.OPTION_Process_Annotations, this.processAnnotations);
		}
		options.put(CompilerOptions.OPTION_ReportFieldHiding, CompilerOptions.IGNORE);
		options.put(CompilerOptions.OPTION_ReportSyntheticAccessEmulation, CompilerOptions.IGNORE);
		options.put(CompilerOptions.OPTION_ReportDeprecation, this.reportDeprecation);
		options.put(CompilerOptions.OPTION_ReportUnusedImport, CompilerOptions.ERROR);
		options.put(CompilerOptions.OPTION_ReportRawTypeReference, CompilerOptions.IGNORE);
		options.put(CompilerOptions.OPTION_ReportUnusedPrivateMember, CompilerOptions.IGNORE);
		return options;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		this.docCommentSupport = CompilerOptions.ENABLED;
		this.reportInvalidJavadoc = CompilerOptions.ERROR;
		this.reportInvalidJavadocVisibility = CompilerOptions.PRIVATE;
		this.reportMissingJavadocTags = CompilerOptions.IGNORE;
		this.reportMissingJavadocComments = CompilerOptions.IGNORE;
		this.reportMissingJavadocCommentsVisibility = CompilerOptions.PUBLIC;
		this.reportDeprecation = CompilerOptions.ERROR;
		this.reportMissingJavadocDescription = CompilerOptions.ALL_STANDARD_TAGS;
	}

	@Override
	protected void runConformTest(String[] testFiles, String expectedOutput) {
		runConformTest(testFiles, expectedOutput, getCompilerOptions(), VMARGS, JAVAC_TEST_OPTIONS);
	}
	@Override
	protected void runNegativeTest(String[] testFiles, String expectedErrors) {
		Runner runner = new Runner();
		runner.testFiles = testFiles;
		runner.expectedCompilerLog = expectedErrors;
		runner.customOptions = getCompilerOptions();
		runner.vmArguments = VMARGS;
		runner.javacTestOptions = JAVAC_TEST_OPTIONS;
		runner.runNegativeTest();
	}

	void runWarningTest(String[] testFiles, String expectedWarnings) {
		this.reportInvalidJavadoc = CompilerOptions.WARNING;
		Runner runner = new Runner();
		runner.testFiles = testFiles;
		runner.expectedCompilerLog = expectedWarnings;
		runner.vmArguments = VMARGS;
		runner.javacTestOptions = JAVAC_TEST_OPTIONS;
		runner.runWarningTest();
	}

	public void test001() {
		this.runNegativeTest(new String[] { "X.java", """
				public class X {
					///
					/// @param parameters array of String
					///
					public int sample(String[] params) {
						return 42;
					}
				}
				""", },

				"----------\n" +
				"1. ERROR in X.java (at line 3)\n" +
				"	/// @param parameters array of String\n" +
				"	           ^^^^^^^^^^\n" +
				"Javadoc: Parameter parameters is not declared\n" +
				"----------\n");
	}
	public void test002() {
		this.runWarningTest(new String[] { "X.java", """
				public class X {
					///
					/// @param params
					///
					public int sample(String[] params) {
						return 42;
					}
					public static void main(String... args) {}
				}
				""", },

				"----------\n" +
				"1. WARNING in X.java (at line 3)\n" +
				"	/// @param params\n" +
				"	           ^^^^^^\n" +
				"Javadoc: Description expected after this reference\n" +
				"----------\n");
	}
	public void test003() {
		this.runConformTest(new String[] { "X.java", """
				public class X {
					///
					/// @param params array of String
					///
					public int sample(String[] params) {
						return 42;
					}
					public static void main(String... args) {}
				}
				""", },
				"");
	}
	public void test004() {
		this.runNegativeTest(new String[] { "X.java", """
				public class X {
					///
					/// @see #method()
					///
					public void sample() {
						return;
					}
				}
				""", },

				"----------\n" +
				"1. ERROR in X.java (at line 3)\n" +
				"	/// @see #method()\n" +
				"	          ^^^^^^\n" +
				"Javadoc: The method method() is undefined for the type X\n" +
				"----------\n");
	}
	public void test005() {
		this.runConformTest(new String[] { "X.java", """
				public class X {
					///
					/// @see #method()
					///
					public void sample() {
						return;
					}
					protected void method() {}
					public static void main(String... args) {}
				}
				""", },
				"");
	}
	public void test006() {
		this.runConformTest(new String[] { "X.java",
				"""
				public class X {
					/// @see #method()
					public static void main(String[] arguments) {
						System.out.println("Hello");
					}
					protected static void method() {}
				}
				""", },
				"Hello");
	}
	public void test007() {
		this.runNegativeTest(new String[] { "X.java",
				"""
				public class X {
					///
					/// @see #method()
					public static void main(String[] arguments) {
						System.out.println("Hello");
					}
				}
				""", },
				"----------\n" +
				"1. ERROR in X.java (at line 3)\n" +
				"	/// @see #method()\n" +
				"	          ^^^^^^\n" +
				"Javadoc: The method method() is undefined for the type X\n" +
				"----------\n");
	}
	public void test008() {
		this.runNegativeTest(new String[] { "X.java",
				"""
				public class X {
					/// @see #method()
					///
					public static void main(String[] arguments) {
						System.out.println("Hello");
					}
				}
				""", },
				"----------\n" +
				"1. ERROR in X.java (at line 2)\n" +
				"	/// @see #method()\n" +
				"	          ^^^^^^\n" +
				"Javadoc: The method method() is undefined for the type X\n" +
				"----------\n");
	}
	public void test009() {
		this.runNegativeTest(new String[] { "X.java",
				"""
				public class X {
					//// @see #method()
					////
					public static void main(String[] arguments) {
						System.out.println("Hello");
					}
				}
				""", },
				"----------\n" +
				"1. ERROR in X.java (at line 2)\n" +
				"	//// @see #method()\n" +
				"	           ^^^^^^\n" +
				"Javadoc: The method method() is undefined for the type X\n" +
				"----------\n");
	}
	public void test010() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.ERROR;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						/// Some text here without the necessary tags for main method
						/// @param arguments array of strings
						/// @return java.lang.Str -- should not raise an error

						/// no tags here
						public static void main(String[] arguments) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 7)\n" +
					"	public static void main(String[] arguments) {\n" +
					"	                                 ^^^^^^^^^\n" +
					"Javadoc: Missing tag for parameter arguments\n" +
					"----------\n",
					JavacTestOptions.Excuse.EclipseWarningConfiguredAsError);
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test011() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.ERROR;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						/// Some text here without the necessary tags for main method
						/// @param arguments array of strings
						/// @return java.lang.Str

						// This line will be ignored and the previous block will be considered as the Javadoc
						public static void main(String[] arguments) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 4)\n" +
					"	/// @return java.lang.Str\n" +
					"	     ^^^^^^\n" +
					"Javadoc: Unexpected tag\n" +
					"----------\n",
					JavacTestOptions.Excuse.EclipseWarningConfiguredAsError);
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test012() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportJavadocDeprecation = CompilerOptions.ERROR;
			this.runWarningTest(new String[] { "X.java",
					"""
					public class X {
						/// Some text here without the necessary tags for main method
						/// @param arguments\s

						// This line will be ignored and the previous block will be considered as the Javadoc
						public static void main(String[] arguments) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. WARNING in X.java (at line 3)\n" +
					"	/// @param arguments \n" +
					"	           ^^^^^^^^^\n" +
					"Javadoc: Description expected after this reference\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test013() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.ERROR;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						/// Some text here without the necessary tags for main method
						/// @param arguments array of strings

						/**
						 * This will be the effective javadoc and will be reported for missing tags
						 */
						public static void main(String[] arguments) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 8)\n" +
					"	public static void main(String[] arguments) {\n" +
					"	                                 ^^^^^^^^^\n" +
					"Javadoc: Missing tag for parameter arguments\n" +
					"----------\n",
					JavacTestOptions.Excuse.EclipseWarningConfiguredAsError);
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test014() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.ERROR;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						/**
						 * Some text here without the necessary tags for main method
						 * @param arguments
						 */

						///
						/// This will be the effective javadoc and will be reported for missing tags
						///
						public static void main(String[] arguments) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 10)\n" +
					"	public static void main(String[] arguments) {\n" +
					"	                                 ^^^^^^^^^\n" +
					"Javadoc: Missing tag for parameter arguments\n" +
					"----------\n",
					JavacTestOptions.Excuse.EclipseWarningConfiguredAsError);
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	// Test mark down links inside []
	public void test015() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						///
						/// Reference to an invalid type [Strings]
						///
						public static void main() {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 3)\n" +
					"	/// Reference to an invalid type [Strings]\n" +
					"	                                  ^^^^^^^\n" +
					"Javadoc: Strings cannot be resolved to a type\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test016() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						///
						/// Reference to an invalid type [java.langs.Strings]
						///
						public static void main() {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 3)\n" +
					"	/// Reference to an invalid type [java.langs.Strings]\n" +
					"	                                  ^^^^^^^^^^^^^^^^^^\n" +
					"Javadoc: java.langs cannot be resolved to a type\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test017() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						///
						/// Reference to an invalid type [Strings] [java.langs.Strings]
						///
						public static void main() {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 3)\n" +
					"	/// Reference to an invalid type [Strings] [java.langs.Strings]\n" +
					"	                                  ^^^^^^^\n" +
					"Javadoc: Strings cannot be resolved to a type\n" +
					"----------\n" +
					"2. ERROR in X.java (at line 3)\n" +
					"	/// Reference to an invalid type [Strings] [java.langs.Strings]\n" +
					"	                                            ^^^^^^^^^^^^^^^^^^\n" +
					"Javadoc: java.langs cannot be resolved to a type\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test018() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						///
						/// Reference to an invalid type [Strings][java.langs.Strings]
						///
						public static void main() {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 3)\n" +
					"	/// Reference to an invalid type [Strings][java.langs.Strings]\n" +
					"	                                           ^^^^^^^^^^^^^^^^^^\n" +
					"Javadoc: java.langs cannot be resolved to a type\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test019() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						///
						/// Reference to an invalid method in a valid type [charArray()][java.lang.String#toCharArrays()]
						///
						public static void main(String[] args) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 3)\n" +
					"	/// Reference to an invalid method in a valid type [charArray()][java.lang.String#toCharArrays()]\n" +
					"	                                                                                  ^^^^^^^^^^^^\n" +
					"Javadoc: The method toCharArrays() is undefined for the type String\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test020() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					public class X {
						///
						/// Reference to an invalid method in a valid type [\\[\\]][java.lang.String#toCharArrays()]
						///
						public static void main(String[] args) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 3)\n" +
					"	/// Reference to an invalid method in a valid type [\\[\\]][java.lang.String#toCharArrays()]\n" +
					"	                                                                           ^^^^^^^^^^^^\n" +
					"Javadoc: The method toCharArrays() is undefined for the type String\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test021() {
		// arrays in method reference lack escaping.
		// TODO specific error message?
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					///
					/// Reference to method with array parameter: [#main(String[])]
					///
					public class X {
						public static void main(String[] args) {
							System.out.println("Hello");
						}
					}
					""", },
					"----------\n" +
					"1. ERROR in X.java (at line 2)\n" +
					"	/// Reference to method with array parameter: [#main(String[])]\n" +
					"	                                                    ^^^^^^^^\n" +
					"Javadoc: Invalid parameters declaration\n" +
					"----------\n",
					JavacTestOptions.Excuse.EclipseWarningConfiguredAsError);
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test022() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runConformTest(new String[] {
					"X.java",
					"""
					import java.lang.annotation.Documented;
					/**
					 * Reference type {@link Documented}:
					 */
					public class X {
						public static void main(String[] args) {
							System.out.println("Hello");
						}
					}
					"""},
					"Hello");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test023() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] {
					"X.java",
					"""
					import java.lang.annotation.Documented;
					/**
					 * Reference type but no reference here - :
					 */
					public class X {
						public static void main(String[] args) {
							System.out.println("Hello");
						}
					}
					"""},
					"----------\n" +
					"1. ERROR in X.java (at line 1)\n" +
					"	import java.lang.annotation.Documented;\n" +
					"	       ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^\n" +
					"The import java.lang.annotation.Documented is never used\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test024() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runConformTest(new String[] { "X.java",
					"""
					import java.lang.annotation.Documented;
					///
					/// Reference type {@link Documented}:
					///
					public class X {
						public static void main(String[] args) {
							System.out.println("Hello");
						}
					}
					"""},
					"Hello");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}
	public void test025() {
		String bkup = this.reportMissingJavadocTags;
		try {
			this.reportMissingJavadocTags = CompilerOptions.IGNORE;
			this.runNegativeTest(new String[] { "X.java",
					"""
					import java.lang.annotation.Documented;
					///
					/// Reference type but no reference here:
					///
					public class X {
						public static void main(String[] args) {
							System.out.println("Hello");
						}
					}
					"""},
					"----------\n" +
					"1. ERROR in X.java (at line 1)\n" +
					"	import java.lang.annotation.Documented;\n" +
					"	       ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^\n" +
					"The import java.lang.annotation.Documented is never used\n" +
					"----------\n");
		} finally {
			this.reportMissingJavadocTags = bkup;
		}
	}

	public void testMarkdownSupportForInlineTags_5010() {
		this.runConformTest(new String[] { "X.java", """
	            public class X {
	                /// {@snippet :
					///   	System.out.println("Hello"); // @highlight substring="println"
					///   	items.add("Java 18");        // @highlight substring="items.add" type="highlighted"
					///   	System.out.println("Item: " + items.get(0)); // @highlight regex="\".*\""
					///   	System.out.println("Item: " + items.get(0)); // @highlight regex="\".*\"" type="highlighted"
					///   	List<String> list = new ArrayList<>(); // @link substring="ArrayList" target="java.util.ArrayList"
					///   	List<String> list = new ArrayList<>(); // @link regex="ArrayList" target="java.util.ArrayList"
					///   	Object obj = new Object(); // @replace substring="Object" replacement="MyClass"
					///   	String s = "foo bar"; // @replace regex="foo" replacement="baz"
					/// }
	                public static void main(String... args) {}
	            }
	            """ },
	            "");
	}

	// URL in a markdown link [text](url) should not be resolved as a type
	public void testUrlLink_5920() {
		this.runConformTest(new String[] { "X.java", """
				/// A link: [Quadtree](https://en.wikipedia.org/wiki/Quadtree).
				/// Two links: [one](https://example.com/one) and [two](https://example.com/two).
				/// A link with text on two lines: [Quad
				/// tree](https://en.wikipedia.org/wiki/Quadtree).
				/// A Unicode space in the URL: [link](https://example.com/a\\u2003b).
				/// Two pairs of brackets: [link][some words](https://example.com).
				/// A link at the end: [Quadtree](https://en.wikipedia.org/wiki/Quadtree).
				public class X {
					public static void main(String[] args) {
						System.out.println("Hello");
					}
				}
				""" },
				"Hello");
	}

	// a ')' inside the title or a balanced one inside the URL does not close the link
	public void testUrlLinkWithTitleAndParentheses_5920() {
		this.runConformTest(new String[] { "X.java", """
				/// Title: [link](https://example.com "title ) [NoSuchType]").
				/// Balanced: [link](https://example.org/a(b)[NoSuchType]).
				/// Escaped: [link](https://example.org/a\\)[NoSuchType]).
				/// Angle brackets: [link](<https://example.org/a)[NoSuchType]>).
				public class X {
					public static void main(String[] args) {
						System.out.println("Hello");
					}
				}
				""" },
				"Hello");
	}

	// a wrong reference after a URL link should still be reported, also after an escaped closing parenthesis
	public void testUrlLinkThenInvalidReference_5920() {
		this.runNegativeTest(new String[] { "X.java", """
				/// A link: [Quadtree](https://en.wikipedia.org/wiki/Quadtree) and [NoSuchType1].
				/// Escaped closing parenthesis: [link](https://example.com\\u0029[NoSuchType2]).
				/// Quote and angle bracket in the URL: [link](https://example.com/it's<b) and [NoSuchType3].
				/// Quote in a title with parentheses: [link](https://example.com (a " b)) and [NoSuchType4].
				/// A reference before the parenthesis: [text][NoSuchType5](https://example.com).
				public class X {
				}
				""" },
				"----------\n" +
				"1. ERROR in X.java (at line 1)\n" +
				"	/// A link: [Quadtree](https://en.wikipedia.org/wiki/Quadtree) and [NoSuchType1].\n" +
				"	                                                                    ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType1 cannot be resolved to a type\n" +
				"----------\n" +
				"2. ERROR in X.java (at line 2)\n" +
				"	/// Escaped closing parenthesis: [link](https://example.com\\u0029[NoSuchType2]).\n" +
				"	                                                                  ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType2 cannot be resolved to a type\n" +
				"----------\n" +
				"3. ERROR in X.java (at line 3)\n" +
				"	/// Quote and angle bracket in the URL: [link](https://example.com/it's<b) and [NoSuchType3].\n" +
				"	                                                                                ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType3 cannot be resolved to a type\n" +
				"----------\n" +
				"4. ERROR in X.java (at line 4)\n" +
				"	/// Quote in a title with parentheses: [link](https://example.com (a \" b)) and [NoSuchType4].\n" +
				"	                                                                                ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType4 cannot be resolved to a type\n" +
				"----------\n" +
				"5. ERROR in X.java (at line 5)\n" +
				"	/// A reference before the parenthesis: [text][NoSuchType5](https://example.com).\n" +
				"	                                               ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType5 cannot be resolved to a type\n" +
				"----------\n");
	}

	// a URL link is normal text: a tag after it is not a block tag, and it is enough as a tag description
	public void testUrlLinkIsText_5920() {
		this.runConformTest(new String[] { "X.java", """
				/// [link](https://example.com) @see NoSuchType
				public class X {
					/// @param x [link](https://example.com)
					/// @return [link](https://example.com)
					static String m(String x) {
						return x;
					}
					/// {@return [link](https://example.com) and {@code x}
					/// }
					static String n() {
						return "Hello";
					}
					public static void main(String[] args) {
						System.out.println(m(n()));
					}
				}
				""" },
				"Hello");
	}

	// [text] is still a reference when the link after it is not complete
	public void testIncompleteUrlLink_5920() {
		this.runNegativeTest(new String[] { "X.java", """
				/// Not closed: [NoSuchType1](unfinished and [NoSuchType2].
				/// Title not closed: [NoSuchType3](https://example.com "title and [NoSuchType4].
				///
				/// Space in the URL: [NoSuchType5](a b b), [NoSuchType6](a(b )).
				/// Line break in the URL: [NoSuchType7](a(b
				/// )), [NoSuchType8](<a
				/// b>). Angle bracket in the URL: [NoSuchType9](<a<b>).
				/// Wrong title: [NoSuchType10](<a>"b"), [NoSuchType11](a "b" "c"), [NoSuchType12](a (b (c))).
				/// Block tag in the next line: [NoSuchType13](https://example.com "title
				/// @since 1")
				public class X {
				}
				""" },
				"----------\n" +
				"1. ERROR in X.java (at line 1)\n" +
				"	/// Not closed: [NoSuchType1](unfinished and [NoSuchType2].\n" +
				"	                 ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType1 cannot be resolved to a type\n" +
				"----------\n" +
				"2. ERROR in X.java (at line 1)\n" +
				"	/// Not closed: [NoSuchType1](unfinished and [NoSuchType2].\n" +
				"	                                              ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType2 cannot be resolved to a type\n" +
				"----------\n" +
				"3. ERROR in X.java (at line 2)\n" +
				"	/// Title not closed: [NoSuchType3](https://example.com \"title and [NoSuchType4].\n" +
				"	                       ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType3 cannot be resolved to a type\n" +
				"----------\n" +
				"4. ERROR in X.java (at line 2)\n" +
				"	/// Title not closed: [NoSuchType3](https://example.com \"title and [NoSuchType4].\n" +
				"	                                                                    ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType4 cannot be resolved to a type\n" +
				"----------\n" +
				"5. ERROR in X.java (at line 4)\n" +
				"	/// Space in the URL: [NoSuchType5](a b b), [NoSuchType6](a(b )).\n" +
				"	                       ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType5 cannot be resolved to a type\n" +
				"----------\n" +
				"6. ERROR in X.java (at line 4)\n" +
				"	/// Space in the URL: [NoSuchType5](a b b), [NoSuchType6](a(b )).\n" +
				"	                                             ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType6 cannot be resolved to a type\n" +
				"----------\n" +
				"7. ERROR in X.java (at line 5)\n" +
				"	/// Line break in the URL: [NoSuchType7](a(b\n" +
				"	                            ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType7 cannot be resolved to a type\n" +
				"----------\n" +
				"8. ERROR in X.java (at line 6)\n" +
				"	/// )), [NoSuchType8](<a\n" +
				"	         ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType8 cannot be resolved to a type\n" +
				"----------\n" +
				"9. ERROR in X.java (at line 7)\n" +
				"	/// b>). Angle bracket in the URL: [NoSuchType9](<a<b>).\n" +
				"	                                    ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType9 cannot be resolved to a type\n" +
				"----------\n" +
				"10. ERROR in X.java (at line 8)\n" +
				"	/// Wrong title: [NoSuchType10](<a>\"b\"), [NoSuchType11](a \"b\" \"c\"), [NoSuchType12](a (b (c))).\n" +
				"	                  ^^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType10 cannot be resolved to a type\n" +
				"----------\n" +
				"11. ERROR in X.java (at line 8)\n" +
				"	/// Wrong title: [NoSuchType10](<a>\"b\"), [NoSuchType11](a \"b\" \"c\"), [NoSuchType12](a (b (c))).\n" +
				"	                                          ^^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType11 cannot be resolved to a type\n" +
				"----------\n" +
				"12. ERROR in X.java (at line 8)\n" +
				"	/// Wrong title: [NoSuchType10](<a>\"b\"), [NoSuchType11](a \"b\" \"c\"), [NoSuchType12](a (b (c))).\n" +
				"	                                                                     ^^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType12 cannot be resolved to a type\n" +
				"----------\n" +
				"13. ERROR in X.java (at line 9)\n" +
				"	/// Block tag in the next line: [NoSuchType13](https://example.com \"title\n" +
				"	                                 ^^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType13 cannot be resolved to a type\n" +
				"----------\n");
	}

	// a link can go on in the next lines, its title is not checked for references
	public void testUrlLinkAcrossLines_5920() {
		this.runNegativeTest(new String[] { "X.java", """
				/// A link going on in the next line: [NoSuchType](https://example.com
				/// "title [NoSuchType]") and [NoSuchType1].
				/// The title goes on in the next lines: [NoSuchType](https://example.com "a
				/// [NoSuchType] b
				/// c") and [NoSuchType2].
				///
				/// > In a block quote: [NoSuchType](https://example.com
				/// > "title [NoSuchType]") and [NoSuchType3].
				///
				/// The next line is not a title: [NoSuchType4](https://example.com
				/// and [NoSuchType5] (b).
				///
				/// A blank line in the title: [NoSuchType6](https://example.com "a
				///
				/// b")
				/// @see NoSuchType7
				public class X {
				}
				""" },
				"----------\n" +
				"1. ERROR in X.java (at line 2)\n" +
				"	/// \"title [NoSuchType]\") and [NoSuchType1].\n" +
				"	                               ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType1 cannot be resolved to a type\n" +
				"----------\n" +
				"2. ERROR in X.java (at line 5)\n" +
				"	/// c\") and [NoSuchType2].\n" +
				"	             ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType2 cannot be resolved to a type\n" +
				"----------\n" +
				"3. ERROR in X.java (at line 8)\n" +
				"	/// > \"title [NoSuchType]\") and [NoSuchType3].\n" +
				"	                                 ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType3 cannot be resolved to a type\n" +
				"----------\n" +
				"4. ERROR in X.java (at line 10)\n" +
				"	/// The next line is not a title: [NoSuchType4](https://example.com\n" +
				"	                                   ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType4 cannot be resolved to a type\n" +
				"----------\n" +
				"5. ERROR in X.java (at line 11)\n" +
				"	/// and [NoSuchType5] (b).\n" +
				"	         ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType5 cannot be resolved to a type\n" +
				"----------\n" +
				"6. ERROR in X.java (at line 13)\n" +
				"	/// A blank line in the title: [NoSuchType6](https://example.com \"a\n" +
				"	                                ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType6 cannot be resolved to a type\n" +
				"----------\n" +
				"7. ERROR in X.java (at line 16)\n" +
				"	/// @see NoSuchType7\n" +
				"	         ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType7 cannot be resolved to a type\n" +
				"----------\n");
	}

	// a block like a heading or a list ends the paragraph, so a link does not go on there
	public void testUrlLinkNotAcrossBlocks_5920() {
		this.runNegativeTest(new String[] { "X.java", """
				/// Heading: [NoSuchType1](https://example.com "title
				/// # [NoSuchType2]")
				///
				/// List: [NoSuchType3](https://example.com "title
				/// - [NoSuchType4]")
				///
				/// Numbered list: [NoSuchType5](https://example.com "title
				/// 1. [NoSuchType6]")
				///
				/// HTML block: [NoSuchType7](https://example.com "title
				/// <div>[NoSuchType8]")
				///
				/// Thematic break: [NoSuchType9](https://example.com "title
				/// ***
				/// [NoSuchType10]")
				///
				/// Not a block: [link](https://example.com "title
				/// #1 -1 2. <b>[NoSuchType]</b>") and [link](https://example.com "title
				///     # [NoSuchType]").
				///
				/// Code block: [NoSuchType11](https://example.com "title
				/// ```
				/// [NoSuchType]")
				/// ```
				public class X {
				}
				""" },
				"----------\n" +
				"1. ERROR in X.java (at line 1)\n" +
				"	/// Heading: [NoSuchType1](https://example.com \"title\n" +
				"	              ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType1 cannot be resolved to a type\n" +
				"----------\n" +
				"2. ERROR in X.java (at line 2)\n" +
				"	/// # [NoSuchType2]\")\n" +
				"	       ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType2 cannot be resolved to a type\n" +
				"----------\n" +
				"3. ERROR in X.java (at line 4)\n" +
				"	/// List: [NoSuchType3](https://example.com \"title\n" +
				"	           ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType3 cannot be resolved to a type\n" +
				"----------\n" +
				"4. ERROR in X.java (at line 5)\n" +
				"	/// - [NoSuchType4]\")\n" +
				"	       ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType4 cannot be resolved to a type\n" +
				"----------\n" +
				"5. ERROR in X.java (at line 7)\n" +
				"	/// Numbered list: [NoSuchType5](https://example.com \"title\n" +
				"	                    ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType5 cannot be resolved to a type\n" +
				"----------\n" +
				"6. ERROR in X.java (at line 8)\n" +
				"	/// 1. [NoSuchType6]\")\n" +
				"	        ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType6 cannot be resolved to a type\n" +
				"----------\n" +
				"7. ERROR in X.java (at line 10)\n" +
				"	/// HTML block: [NoSuchType7](https://example.com \"title\n" +
				"	                 ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType7 cannot be resolved to a type\n" +
				"----------\n" +
				"8. ERROR in X.java (at line 11)\n" +
				"	/// <div>[NoSuchType8]\")\n" +
				"	          ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType8 cannot be resolved to a type\n" +
				"----------\n" +
				"9. ERROR in X.java (at line 13)\n" +
				"	/// Thematic break: [NoSuchType9](https://example.com \"title\n" +
				"	                     ^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType9 cannot be resolved to a type\n" +
				"----------\n" +
				"10. ERROR in X.java (at line 15)\n" +
				"	/// [NoSuchType10]\")\n" +
				"	     ^^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType10 cannot be resolved to a type\n" +
				"----------\n" +
				"11. ERROR in X.java (at line 21)\n" +
				"	/// Code block: [NoSuchType11](https://example.com \"title\n" +
				"	                 ^^^^^^^^^^^^\n" +
				"Javadoc: NoSuchType11 cannot be resolved to a type\n" +
				"----------\n");
	}

	// simple type names in package-info.java are fine when they can be resolved, like javadoc does
	public void testPackageInfoSimpleName_5920() {
		this.runNegativeTest(new String[] {
				"p/A.java", """
				package p;
				/// See [Quadtree](https://en.wikipedia.org/wiki/Quadtree).
				public class A {
				}
				""",
				"p/package-info.java", """
				/// See [A], [p.A], [A][p.A] and [String].
				/// But not [NoSuchType].
				package p;
				""" },
				"----------\n" +
				"1. ERROR in p\\package-info.java (at line 2)\n" +
				"	/// But not [NoSuchType].\n" +
				"	             ^^^^^^^^^^\n" +
				"Javadoc: NoSuchType cannot be resolved to a type\n" +
				"----------\n");
	}
}
