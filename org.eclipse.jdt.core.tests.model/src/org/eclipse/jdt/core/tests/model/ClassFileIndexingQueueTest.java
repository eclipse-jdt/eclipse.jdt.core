/*******************************************************************************
 * Copyright (c) 2026 Nolwenn Doucet and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Nolwenn Doucet - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.model;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.core.search.IJavaSearchScope;
import org.eclipse.jdt.core.search.SearchDocument;
import org.eclipse.jdt.core.search.SearchParticipant;
import org.eclipse.jdt.internal.compiler.lookup.TypeConstants;
import org.eclipse.jdt.internal.core.JavaModelManager;
import org.eclipse.jdt.internal.core.index.FileIndexLocation;
import org.eclipse.jdt.internal.core.index.Index;
import org.eclipse.jdt.internal.core.search.JavaSearchDocument;
import org.eclipse.jdt.internal.core.search.JavaSearchParticipant;
import org.eclipse.jdt.internal.core.search.indexing.ClassFileIndexingQueue;
import org.eclipse.jdt.internal.core.search.indexing.IndexManager;

/**
 * Tests that {@link ClassFileIndexingQueue} makes the same index as when the class files are indexed one after another
 * without it.
 * <p>
 * Most tests need no thread: the parser of the queue only puts its tasks, one for each class file, in a
 * {@link #tasks list}, and the test runs them when it wants. The entries go into the index at once.
 * </p>
 */
public class ClassFileIndexingQueueTest extends TestCase {

	private static final long TIMEOUT_SECONDS = 30;
	private static final String LIBRARY = "/lib.jar";
	private static final SearchParticipant PARTICIPANT = new JavaSearchParticipant();

	private record ClassFile(String name, byte[] contents) {
		String path() {
			return LIBRARY + IJavaSearchScope.JAR_FILE_ENTRY_SEPARATOR + this.name;
		}
	}

	private static List<ClassFile> allClassFiles;

	private final BlockingDeque<Runnable> tasks = new LinkedBlockingDeque<>();
	private final List<File> files = new ArrayList<>();

	public static Test suite() {
		return new TestSuite(ClassFileIndexingQueueTest.class);
	}

	public ClassFileIndexingQueueTest(String name) {
		super(name);
	}

	@Override
	protected void tearDown() throws Exception {
		this.files.forEach(File::delete);
		super.tearDown();
	}

	// ---- the index is the same as without the queue

	public void testParsedByThreads() throws Exception {
		List<ClassFile> library = allClassFiles();
		for (int threads : new int[] { 1, 2, 4 }) {
			try (ExecutorService parser = Executors.newFixedThreadPool(threads);
					ExecutorService writer = Executors.newSingleThreadExecutor()) {
				assertSameIndex(indexWithoutQueue(library), indexWithQueue(library, parser, writer, 16));
			}
		}
	}

	/** As when the number of threads is set to 0. */
	public void testParsedInTheIndexingThread() throws Exception {
		List<ClassFile> library = allClassFiles();

		assertSameIndex(indexWithoutQueue(library), indexWithQueue(library, Runnable::run, 0));
	}

	public void testParsedInReverseOrder() throws Exception {
		List<ClassFile> library = classFiles(3);
		Index index = newIndex();

		try (ClassFileIndexingQueue queue = queue(PARTICIPANT, index)) {
			addAll(library, queue);
			while (!this.tasks.isEmpty())
				this.tasks.removeLast().run();
			queue.finish();
		}

		assertSameIndex(indexWithoutQueue(library), index);
	}

	public void testClassFileIndexedAgain() throws Exception {
		ClassFile first = classFiles(3).get(0), second = classFiles(3).get(1), third = classFiles(3).get(2);
		List<ClassFile> library = List.of(first, second, new ClassFile(first.name(), third.contents()));

		assertSameIndex(indexWithoutQueue(library), indexWithQueue(library, Runnable::run, 0));
	}

	/** The entries found before the error are forgotten, as well as those of the valid class file indexed before. */
	public void testBrokenClassFileIndexedAgain() throws Exception {
		ClassFile first = classFiles(2).get(0), second = classFiles(2).get(1);
		List<ClassFile> library = List.of(first, second, new ClassFile(first.name(), breakMethodSignatures(first.contents())));

		Index index = indexWithQueue(library, Runnable::run, 0);

		assertEquals(List.of(second.name()), documents(index));
		assertSameIndex(indexWithoutQueue(library), index);
	}

	// ---- what the indexing thread sees

	public void testExceptionWhileParsing() throws Exception {
		List<ClassFile> library = classFiles(3);
		IllegalStateException failure = new IllegalStateException();
		SearchParticipant failsOnSecond = participant(document -> {
			if (document.getPath().equals(library.get(1).path()))
				throw failure;
		});
		Index index = newIndex();

		try (ClassFileIndexingQueue queue = queue(failsOnSecond, index)) {
			addAll(library, queue);
			this.tasks.forEach(Runnable::run);
			queue.finish();
			fail("the exception must be thrown");
		} catch (IllegalStateException e) {
			assertSame(failure, e);
		}

		assertEquals(List.of(library.get(0).name()), documents(index));
	}

	public void testCloseForgetsClassFiles() throws Exception {
		List<String> parsed = new ArrayList<>();
		Index index = newIndex();

		try (ClassFileIndexingQueue queue = queue(participant(document -> parsed.add(document.getPath())), index)) {
			addAll(classFiles(2), queue);
		}
		this.tasks.forEach(Runnable::run); // as threads that were late

		assertEquals(List.of(), parsed);
		assertEquals(List.of(), documents(index));
	}

	/** The indexing thread gives up the write lock of the index after close(), so no other thread may write it then. */
	public void testCloseWaitsForTheWriter() throws Exception {
		BlockingDeque<Runnable> writes = new LinkedBlockingDeque<>();
		Index index = newIndex();
		ClassFileIndexingQueue queue = queue(PARTICIPANT, index, writes::add);
		addAll(classFiles(2), queue);
		this.tasks.remove().run(); // the first class file is parsed, the second one is not

		Thread closing = new Thread(queue::close);
		closing.start();
		waitUntil(() -> closing.getState() == Thread.State.WAITING);
		writes.remove().run();
		closing.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));

		assertFalse(closing.isAlive());
		assertEquals(List.of(), List.copyOf(writes));
		assertEquals(List.of(classFiles(1).get(0).name()), documents(index));
	}

	/** With a read-ahead of 2, the third class file is given to the executor, then the queue waits for the first one. */
	public void testReadAhead() throws Exception {
		List<ClassFile> library = classFiles(4);
		FutureTask<Index> indexing = new FutureTask<>(() -> indexWithQueue(library, this.tasks::add, 2));
		Thread indexingThread = new Thread(indexing);
		indexingThread.start();

		waitUntil(() -> !this.tasks.isEmpty() && indexingThread.getState() == Thread.State.WAITING);
		assertEquals(3, this.tasks.size());

		for (int i = 0; i < library.size(); i++)
			this.tasks.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS).run();
		assertSameIndex(indexWithoutQueue(library), indexing.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
	}

	public void testInterruptDoesNotStopTheIndexing() throws Exception {
		List<ClassFile> library = allClassFiles();
		try (ExecutorService executor = Executors.newFixedThreadPool(1)) {
			Thread.currentThread().interrupt();
			Index index;
			boolean leftInterrupted;
			try {
				index = indexWithQueue(library, executor, 1);
			} finally {
				leftInterrupted = Thread.interrupted();
			}

			assertTrue(leftInterrupted);
			assertSameIndex(indexWithoutQueue(library), index);
		}
	}

	/** A search that waits for the index raises the priority of the indexing thread, here once the class file is given. */
	public void testParsedAtThePriorityOfTheIndexingThread() throws Exception {
		List<Integer> priorities = new ArrayList<>();
		SearchParticipant participant = participant(_ -> priorities.add(Thread.currentThread().getPriority()));
		int originalPriority = Thread.currentThread().getPriority();

		try (ClassFileIndexingQueue queue = queue(participant, newIndex())) {
			addAll(classFiles(1), queue);
			Thread.currentThread().setPriority(Thread.MAX_PRIORITY);
			Thread parsingThread = new Thread(this.tasks.remove());
			parsingThread.setPriority(Thread.MIN_PRIORITY);
			parsingThread.start();
			parsingThread.join();
		} finally {
			Thread.currentThread().setPriority(originalPriority);
		}

		assertEquals(List.of(Thread.MAX_PRIORITY), priorities);
	}

	// ---- jars indexed by the index manager, with the threads that the libraries share

	public void testJar() throws Exception {
		IPath jar = createJar(allClassFiles());
		IndexManager manager = JavaModelManager.getIndexManager();
		try {
			manager.indexLibrary(jar, null, null);

			assertJarIndexed(allClassFiles(), jar);
		} finally {
			manager.removeIndex(jar);
		}
	}

	public void testJarIndexedAgainAfterCancel() throws Exception {
		if (ClassFileIndexingQueue.THREADS == 0)
			return; // no thread to wait for
		List<ClassFile> library = allClassFiles();
		IPath jar = createJar(library);
		IndexManager manager = JavaModelManager.getIndexManager();
		manager.waitForIndex(true, null);
		CountDownLatch release = new CountDownLatch(1);

		try (ClassFileIndexingQueue other = ClassFileIndexingQueue.forLibrary(participant(_ -> await(release)), newIndex())) {
			// another library keeps the threads busy, so the indexing of the jar waits for its first class files
			addAll(library.subList(0, ClassFileIndexingQueue.THREADS), other);
			manager.indexLibrary(jar, null, null);
			waitUntil(ClassFileIndexingQueueTest::isJarWaiting);
			Index cancelled = manager.getIndex(jar, true, false);

			// discardJobs() cancels the indexing, then waits until it stops, which it does once the threads are free
			Thread discarding = new Thread(() -> manager.discardJobs(jar.toString()));
			discarding.start();
			waitUntil(() -> discarding.getState() == Thread.State.TIMED_WAITING);
			release.countDown();
			discarding.join();
			assertTrue(documents(cancelled).size() < library.size());

			manager.indexLibrary(jar, null, null);
			assertJarIndexed(library, jar);
		} finally {
			release.countDown();
			manager.removeIndex(jar);
		}
	}

	private static boolean isJarWaiting() {
		return Thread.getAllStackTraces().values().stream().map(Arrays::toString)
				.anyMatch(stack -> stack.contains("AddJarFileToIndex.execute") && stack.contains("ClassFileIndexingQueue.waitFor"));
	}

	private IPath createJar(List<ClassFile> library) throws IOException {
		File jar = newFile(".jar");
		try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar.toPath()))) {
			for (ClassFile classFile : library) {
				zip.putNextEntry(new ZipEntry(classFile.name()));
				zip.write(classFile.contents());
			}
		}
		return IPath.fromFile(jar);
	}

	private static void assertJarIndexed(List<ClassFile> library, IPath jar) throws IOException {
		IndexManager manager = JavaModelManager.getIndexManager();
		manager.waitForIndex(true, null);
		List<String> expected = Stream.concat(library.stream().map(ClassFile::name), Stream.of(TypeConstants.AUTOMATIC_MODULE_NAME))
				.sorted().toList();
		assertEquals(expected, documents(manager.getIndex(jar, true, false)));
	}

	// ---- helpers

	/** The class files of java.util.concurrent. */
	private static synchronized List<ClassFile> allClassFiles() throws IOException {
		if (allClassFiles == null) {
			Path module = FileSystems.getFileSystem(URI.create("jrt:/")).getPath("/modules/java.base");
			List<ClassFile> list = new ArrayList<>();
			try (Stream<Path> paths = Files.list(module.resolve("java/util/concurrent"))) {
				for (Path path : paths.filter(p -> p.toString().endsWith(".class")).sorted().toList())
					list.add(new ClassFile(module.relativize(path).toString(), Files.readAllBytes(path)));
			}
			allClassFiles = List.copyOf(list);
		}
		return allClassFiles;
	}

	private static List<ClassFile> classFiles(int count) throws IOException {
		return allClassFiles().subList(0, count);
	}

	/** The indexer rejects a signature without closing parenthesis, after it has found the entries of the type. */
	private static byte[] breakMethodSignatures(byte[] classFile) {
		return new String(classFile, StandardCharsets.ISO_8859_1).replace("()V", "(?V").getBytes(StandardCharsets.ISO_8859_1);
	}

	private Index indexWithoutQueue(List<ClassFile> library) throws IOException {
		Index index = newIndex();
		for (ClassFile classFile : library) {
			SearchDocument document = new JavaSearchDocument(classFile.path(), classFile.contents(), PARTICIPANT);
			document.setIndex(index);
			PARTICIPANT.indexDocument(document, null);
		}
		return index;
	}

	private Index indexWithQueue(List<ClassFile> library, Executor parser, int readAhead) throws IOException {
		return indexWithQueue(library, parser, Runnable::run, readAhead);
	}

	private Index indexWithQueue(List<ClassFile> library, Executor parser, Executor writer, int readAhead) throws IOException {
		Index index = newIndex();
		try (ClassFileIndexingQueue queue = new ClassFileIndexingQueue(PARTICIPANT, index, null, parser, writer, readAhead)) {
			addAll(library, queue);
			queue.finish();
		}
		return index;
	}

	/** A queue whose class files are parsed when the test runs the {@link #tasks}. */
	private ClassFileIndexingQueue queue(SearchParticipant participant, Index index) {
		return queue(participant, index, Runnable::run);
	}

	private ClassFileIndexingQueue queue(SearchParticipant participant, Index index, Executor writer) {
		return new ClassFileIndexingQueue(participant, index, null, this.tasks::add, writer, 10);
	}

	private static void addAll(List<ClassFile> library, ClassFileIndexingQueue queue) {
		for (ClassFile classFile : library)
			queue.add(classFile.path(), classFile.contents());
	}

	private static SearchParticipant participant(Consumer<SearchDocument> beforeParsing) {
		return new JavaSearchParticipant() {
			@Override
			public void indexDocument(SearchDocument document, IPath indexPath) {
				beforeParsing.accept(document);
				super.indexDocument(document, indexPath);
			}
		};
	}

	private Index newIndex() throws IOException {
		File file = newFile(".index");
		file.delete(); // let the index create it
		return new Index(new FileIndexLocation(file), LIBRARY, false);
	}

	private synchronized File newFile(String suffix) throws IOException {
		File file = File.createTempFile("classFiles", suffix);
		this.files.add(file);
		return file;
	}

	private static List<String> documents(Index index) throws IOException {
		String[] names = index.queryDocumentNames(null);
		if (names == null)
			return List.of(); // the index is empty
		return Stream.of(names).sorted().toList();
	}

	/** Saves both indexes, and compares their files. */
	private static void assertSameIndex(Index expected, Index actual) throws IOException {
		expected.save();
		actual.save();
		assertEquals("first different byte", -1, Files.mismatch(expected.getIndexFile().toPath(), actual.getIndexFile().toPath()));
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (!condition.getAsBoolean()) {
			assertTrue("timed out", System.nanoTime() < deadline);
			Thread.sleep(1);
		}
	}
}
