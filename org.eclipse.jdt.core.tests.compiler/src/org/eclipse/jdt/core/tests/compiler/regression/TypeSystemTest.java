/*******************************************************************************
 * Copyright (c) 2026 Nolwenn Doucet and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler.regression;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.eclipse.jdt.core.tests.util.AbstractCompilerTest;
import org.eclipse.jdt.core.tests.util.Util;
import org.eclipse.jdt.internal.compiler.CompilationResult;
import org.eclipse.jdt.internal.compiler.ast.CompilationUnitDeclaration;
import org.eclipse.jdt.internal.compiler.ast.TypeDeclaration;
import org.eclipse.jdt.internal.compiler.ast.Wildcard;
import org.eclipse.jdt.internal.compiler.batch.FileSystem;
import org.eclipse.jdt.internal.compiler.env.AccessRestriction;
import org.eclipse.jdt.internal.compiler.env.IBinaryType;
import org.eclipse.jdt.internal.compiler.env.ICompilationUnit;
import org.eclipse.jdt.internal.compiler.env.ISourceType;
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions;
import org.eclipse.jdt.internal.compiler.impl.ITypeRequestor;
import org.eclipse.jdt.internal.compiler.lookup.AnnotatableTypeSystem;
import org.eclipse.jdt.internal.compiler.lookup.AnnotationBinding;
import org.eclipse.jdt.internal.compiler.lookup.Binding;
import org.eclipse.jdt.internal.compiler.lookup.ClassScope;
import org.eclipse.jdt.internal.compiler.lookup.CompilationUnitScope;
import org.eclipse.jdt.internal.compiler.lookup.LookupEnvironment;
import org.eclipse.jdt.internal.compiler.lookup.PackageBinding;
import org.eclipse.jdt.internal.compiler.lookup.ParameterizedTypeBinding;
import org.eclipse.jdt.internal.compiler.lookup.ReferenceBinding;
import org.eclipse.jdt.internal.compiler.lookup.SourceTypeBinding;
import org.eclipse.jdt.internal.compiler.lookup.TypeBinding;
import org.eclipse.jdt.internal.compiler.lookup.TypeConstants;
import org.eclipse.jdt.internal.compiler.lookup.TypeIds;
import org.eclipse.jdt.internal.compiler.lookup.TypeSystem;
import org.eclipse.jdt.internal.compiler.lookup.WildcardBinding;

/**
 * Tests how {@link TypeSystem} keeps and finds the wildcards that it has created.
 */
public class TypeSystemTest extends AbstractCompilerTest {

	private LookupEnvironment environment;
	private InspectableTypeSystem typeSystem;
	private ReferenceBinding list;
	private ReferenceBinding set;
	private ReferenceBinding string;
	private ReferenceBinding number;
	private AnnotationBinding[] annotations;

	public TypeSystemTest(String name) {
		super(name);
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		this.environment = new LookupEnvironment(null, new CompilerOptions(), null, null);
		this.typeSystem = new InspectableTypeSystem(this.environment);
		this.list = createType("List");
		this.set = createType("Set");
		this.string = createType("String");
		this.number = createType("Number");
		this.annotations = new AnnotationBinding[] { new AnnotationBinding(createType("Marker"), Binding.NO_ELEMENT_VALUE_PAIRS) };
	}

	public void testSameWildcardIsReused() {
		WildcardBinding wildcard = extendsWildcard(this.list, this.string);

		assertSame(wildcard, extendsWildcard(this.list, this.string));
	}

	public void testSameWildcardIsReusedWithoutAnnotationSupport() {
		TypeSystem plain = new TypeSystem(this.environment);
		ParameterizedTypeBinding setOfString = plain.getParameterizedType(this.set, new TypeBinding[] { this.string }, null);
		WildcardBinding extendsString = plain.getWildcard(this.list, 0, this.string, null, Wildcard.EXTENDS);
		WildcardBinding extendsSetOfString = plain.getWildcard(this.list, 0, setOfString, null, Wildcard.EXTENDS);

		assertSame(extendsString, plain.getWildcard(this.list, 0, this.string, null, Wildcard.EXTENDS));
		assertSame(extendsSetOfString, plain.getWildcard(this.list, 0, setOfString, null, Wildcard.EXTENDS));
	}

	public void testExtendsObjectIsTheUnboundWildcardWithoutAnnotationSupport() {
		TypeSystem plain = new TypeSystem(this.environment);
		ReferenceBinding object = createObjectType();
		WildcardBinding unbound = plain.getWildcard(this.list, 0, null, null, Wildcard.UNBOUND);

		assertSame(unbound, plain.getWildcard(this.list, 0, object, null, Wildcard.EXTENDS));
	}

	public void testWildcardWithoutGenericTypeIsReusedWithoutAnnotationSupport() {
		TypeSystem plain = new TypeSystem(this.environment);
		WildcardBinding wildcard = plain.getWildcard(null, 0, this.string, null, Wildcard.EXTENDS);

		assertSame(ReferenceBinding.LUB_GENERIC, wildcard.genericType);
		assertSame(wildcard, plain.getWildcard(null, 0, this.string, null, Wildcard.EXTENDS));
	}

	public void testDifferentWildcardsAreNotMixedUp() {
		TypeBinding[] otherBounds = { this.number };
		WildcardBinding wildcard = extendsWildcard(this.list, this.string);

		assertNotSame("other generic type", wildcard, extendsWildcard(this.set, this.string));
		assertNotSame("other bound", wildcard, extendsWildcard(this.list, this.number));
		assertNotSame("other rank", wildcard, this.typeSystem.getWildcard(this.list, 1, this.string, null, Wildcard.EXTENDS));
		assertNotSame("other kind", wildcard, this.typeSystem.getWildcard(this.list, 0, this.string, null, Wildcard.SUPER));
		assertNotSame("more bounds", wildcard, this.typeSystem.getWildcard(this.list, 0, this.string, otherBounds, Wildcard.EXTENDS));
	}

	public void testExtendsObjectIsTheUnboundWildcard() {
		ReferenceBinding object = createObjectType();
		WildcardBinding unbound = this.typeSystem.getWildcard(this.list, 0, null, null, Wildcard.UNBOUND);

		assertSame(unbound, extendsWildcard(this.list, object));
	}

	/** The compiler creates such wildcards for the bounds that several types have in common. */
	public void testWildcardWithoutGenericTypeIsReused() {
		WildcardBinding wildcard = extendsWildcard(null, this.string);

		assertSame(ReferenceBinding.LUB_GENERIC, wildcard.genericType);
		assertSame(wildcard, extendsWildcard(null, this.string));
	}

	public void testOnlyAWildcardWithMoreBoundsIsAnIntersection() {
		TypeBinding[] otherBounds = { this.number };
		WildcardBinding wildcard = extendsWildcard(this.list, this.string);
		WildcardBinding intersection = this.typeSystem.getWildcard(this.list, 0, this.string, otherBounds, Wildcard.EXTENDS);

		assertNull(wildcard.otherBounds);
		assertEquals(Binding.WILDCARD_TYPE, wildcard.kind());
		assertEquals(Binding.INTERSECTION_TYPE, intersection.kind());
		assertSame(intersection, this.typeSystem.getWildcard(this.list, 0, this.string, otherBounds, Wildcard.EXTENDS));
	}

	/** Such a wildcard is derived from its bound, not from its generic type. */
	public void testWildcardBoundedByParameterizedTypeIsReused() {
		ParameterizedTypeBinding setOfString = parameterize(this.set, this.string);
		WildcardBinding wildcard = extendsWildcard(this.list, setOfString);
		WildcardBinding annotated = annotatedExtendsWildcard(this.list, setOfString);

		assertSame(wildcard, extendsWildcard(this.list, setOfString));
		assertSame(annotated, annotatedExtendsWildcard(this.list, setOfString));
		assertNotSame("other generic type", wildcard, extendsWildcard(this.set, setOfString));
	}

	public void testAnnotatedWildcardIsReused() {
		WildcardBinding naked = extendsWildcard(this.list, this.string);
		WildcardBinding annotated = annotatedExtendsWildcard(this.list, this.string);

		assertNotSame(naked, annotated);
		assertEquals(naked.id, annotated.id);
		assertSame(annotated, annotatedExtendsWildcard(this.list, this.string));
		assertSame(naked, extendsWildcard(this.list, this.string));
		TypeBinding[] annotatedVariants = this.typeSystem.getAnnotatedTypes(naked);
		assertEquals(1, annotatedVariants.length);
		assertSame(annotated, annotatedVariants[0]);
	}

	/** Looking up a wildcard must not go through all the parameterizations of its generic type. */
	public void testWildcardsAreKeptApartFromParameterizedTypes() {
		ParameterizedTypeBinding listOfString = parameterize(this.list, this.string);
		WildcardBinding wildcard = extendsWildcard(this.list, this.string);
		WildcardBinding annotated = annotatedExtendsWildcard(this.list, this.string);

		assertEquals(List.of(wildcard, annotated), List.of(this.typeSystem.wildcardsOf(this.list)));
		List<TypeBinding> otherTypes = Arrays.asList(this.typeSystem.typesOf(this.list));
		assertTrue(otherTypes.contains(listOfString));
		assertFalse(otherTypes.contains(wildcard));
		assertFalse(otherTypes.contains(annotated));
	}

	public void testResetForgetsWildcards() {
		extendsWildcard(this.list, this.string);

		this.typeSystem.reset();

		assertEquals(0, this.typeSystem.wildcardsOf(this.list).length);
	}

	public void testWildcardOfUnresolvedTypeIsReusedOnceResolved() {
		BinaryTypeRequestor requestor = new BinaryTypeRequestor();
		CompilerOptions options = new CompilerOptions(Map.of(
				CompilerOptions.OPTION_Compliance, CompilerOptions.VERSION_1_8,
				CompilerOptions.OPTION_Source, CompilerOptions.VERSION_1_8));
		FileSystem classLibraries = new FileSystem(Util.getJavaClassLibs(), new String[0], null);
		try {
			LookupEnvironment binaries = new LookupEnvironment(requestor, options, null, classLibraries);
			requestor.environment = binaries;
			ReferenceBinding unresolved = binaries.getTypeFromConstantPoolName("java/util/List".toCharArray(), 0, -1, false, null);
			assertTrue(unresolved.isUnresolvedType());
			WildcardBinding wildcard = binaries.createWildcard(unresolved, 0, null, null, Wildcard.UNBOUND);

			ReferenceBinding resolved = binaries.getType(TypeConstants.JAVA_UTIL_LIST);

			assertFalse(resolved.isUnresolvedType());
			assertSame(wildcard, binaries.createWildcard(resolved, 0, null, null, Wildcard.UNBOUND));
		} finally {
			classLibraries.cleanup();
		}
	}

	private WildcardBinding extendsWildcard(ReferenceBinding genericType, TypeBinding bound) {
		return this.typeSystem.getWildcard(genericType, 0, bound, null, Wildcard.EXTENDS);
	}

	private WildcardBinding annotatedExtendsWildcard(ReferenceBinding genericType, TypeBinding bound) {
		return this.typeSystem.getWildcard(genericType, 0, bound, null, Wildcard.EXTENDS, this.annotations);
	}

	private ParameterizedTypeBinding parameterize(ReferenceBinding genericType, TypeBinding argument) {
		return this.typeSystem.getParameterizedType(genericType, new TypeBinding[] { argument }, null);
	}

	private ReferenceBinding createObjectType() {
		ReferenceBinding object = createType("Object");
		object.id = TypeIds.T_JavaLangObject;
		return object;
	}

	private SourceTypeBinding createType(String name) {
		CompilationResult result = new CompilationResult((name + ".java").toCharArray(), 0, 1, 0);
		CompilationUnitDeclaration unit = new CompilationUnitDeclaration(null, result, 0);
		TypeDeclaration declaration = new TypeDeclaration(result);
		declaration.name = name.toCharArray();
		ClassScope scope = new ClassScope(new CompilationUnitScope(unit, this.environment), declaration);
		return new SourceTypeBinding(new char[][] { declaration.name }, this.environment.defaultPackage, scope);
	}

	private static class InspectableTypeSystem extends AnnotatableTypeSystem {

		InspectableTypeSystem(LookupEnvironment environment) {
			super(environment);
		}

		TypeBinding[] typesOf(TypeBinding keyType) {
			return getDerivedTypes(keyType);
		}

		WildcardBinding[] wildcardsOf(TypeBinding keyType) {
			return getDerivedWildcards(keyType);
		}
	}

	private static class BinaryTypeRequestor implements ITypeRequestor {

		LookupEnvironment environment;

		@Override
		public void accept(IBinaryType binaryType, PackageBinding packageBinding, AccessRestriction accessRestriction) {
			this.environment.createBinaryTypeFrom(binaryType, packageBinding, accessRestriction);
		}

		@Override
		public void accept(ICompilationUnit unit, AccessRestriction accessRestriction) {
			// not used
		}

		@Override
		public void accept(ISourceType[] sourceType, PackageBinding packageBinding, AccessRestriction accessRestriction) {
			// not used
		}
	}
}
