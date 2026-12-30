/*******************************************************************************
 * Copyright (c) 2026 vogella GmbH and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Lars Vogel - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.internal.core.search.matching;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileReader;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFormatException;
import org.eclipse.jdt.internal.compiler.env.AccessRuleSet;
import org.eclipse.jdt.internal.compiler.env.NameEnvironmentAnswer;
import org.eclipse.jdt.internal.compiler.util.SuffixConstants;
import org.eclipse.jdt.internal.compiler.util.Util;
import org.eclipse.jdt.internal.core.builder.ClasspathLocation;

/**
 * An external class folder that is read from the file system, as its linked folder is not ready yet.
 */
class ClasspathExternalDirectory extends ClasspathLocation {

private final Path folder;
/** The names of the class files by qualified package name, separated by / */
private final Map<String, Set<String>> classFileNames = new HashMap<>();

ClasspathExternalDirectory(IPath folder, AccessRuleSet accessRuleSet) {
	this.folder = folder.toPath();
	this.accessRuleSet = accessRuleSet;
	readClassFileNames();
}

private void readClassFileNames() {
	try {
		Files.walkFileTree(this.folder, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
				String fileName = file.getFileName().toString();
				if (Util.isClassFileName(fileName)) {
					String packageName = ClasspathExternalDirectory.this.folder.relativize(file.getParent()).toString().replace('\\', '/');
					Set<String> fileNames = ClasspathExternalDirectory.this.classFileNames.get(packageName);
					if (fileNames == null) {
						ClasspathExternalDirectory.this.classFileNames.put(packageName, fileNames = new HashSet<>());
					}
					fileNames.add(fileName);
				}
				return FileVisitResult.CONTINUE;
			}
			@Override
			public FileVisitResult visitFileFailed(Path file, IOException e) {
				return FileVisitResult.CONTINUE; // treat as if missing
			}
		});
	} catch (IOException e) {
		org.eclipse.jdt.internal.core.util.Util.log(e, "Failed to scan packages of " + this.folder); //$NON-NLS-1$
	}
}

@Override
public NameEnvironmentAnswer findClass(String typeName, String qualifiedPackageName, String moduleName, String qualifiedBinaryFileName) {
	return findClass(typeName, qualifiedPackageName, moduleName, qualifiedBinaryFileName, false, null);
}

@Override
public NameEnvironmentAnswer findClass(String binaryFileName, String qualifiedPackageName, String moduleName, String qualifiedBinaryFileName,
		boolean asBinaryOnly, Predicate<String> moduleNameFilter) {
	if (!this.classFileNames.getOrDefault(qualifiedPackageName, Set.of()).contains(binaryFileName)) {
		return null;
	}
	try {
		ClassFileReader reader = ClassFileReader.read(this.folder.resolve(qualifiedBinaryFileName).toFile());
		if (reader.moduleName == null && this.module != null) {
			reader.moduleName = this.module.name();
		}
		String fileNameWithoutExtension = qualifiedBinaryFileName.substring(0, qualifiedBinaryFileName.length() - SuffixConstants.SUFFIX_CLASS.length);
		return createAnswer(fileNameWithoutExtension, reader, reader.moduleName);
	} catch (ClassFormatException | IOException e) {
		return null;
	}
}

@Override
public boolean isPackage(String qualifiedPackageName, String moduleName) {
	if (moduleName != null && (this.module == null || !moduleName.equals(String.valueOf(this.module.name())))) {
		return false;
	}
	String prefix = qualifiedPackageName.isEmpty() ? qualifiedPackageName : qualifiedPackageName + '/';
	return this.classFileNames.keySet().stream().anyMatch(name -> name.equals(qualifiedPackageName) || name.startsWith(prefix));
}

@Override
public boolean hasCompilationUnit(String qualifiedPackageName, String moduleName) {
	return this.classFileNames.containsKey(qualifiedPackageName);
}

@Override
public char[][] listPackages() {
	return this.classFileNames.keySet().stream().map(name -> name.replace('/', '.').toCharArray()).toArray(char[][]::new);
}

@Override
public IPath getProjectRelativePath() {
	return null;
}

@Override
public boolean equals(Object o) {
	return o instanceof ClasspathExternalDirectory other && this.folder.equals(other.folder) && areAllModuleOptionsEqual(other);
}

@Override
public int hashCode() {
	return this.folder.hashCode();
}

@Override
public String toString() {
	return "External classpath directory " + this.folder; //$NON-NLS-1$
}

@Override
public String debugPathString() {
	return this.folder.toString();
}
}
