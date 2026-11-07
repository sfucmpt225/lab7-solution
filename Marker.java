/*
 * Marker: the automatic marker for "Assignment: AVL Trees" (ADS101).
 *
 * 7 methods x 5 test cases = 35 test cases, 100 marks. A test case is worth
 * 2, 3 or 4 marks, depending on the method (see Spec below). Only results are
 * marked: there are no marks for style or comments. The test cases are in the
 * TEST CASES section below and match the Marking table in the students'
 * README.md.
 *
 * Needs a JDK (not just a JRE), version 11 or newer. Use the newest JDK you
 * have (17 or 21), so that a student who used newer Java syntax still compiles.
 *
 *     javac Marker.java
 *     java Marker student1-submission.zip     mark one submission and print its report
 *     java Marker submissions/                mark every .zip file in a folder
 *     java Marker a.zip b.zip c.zip           mark several submissions
 *
 * With more than one submission, the marker prints one line per submission and
 * writes marking-results/grades.csv plus one report per submission in
 * marking-results/reports/ (ready to send back to students).
 *
 * A submission can also be a .java file or an unzipped folder, which is handy
 * for checking the marker itself:   java Marker solution/AVLTree.java
 *
 * What the marker does on its own:
 *   - Finds AVLTree.java anywhere in the zip (a subfolder is fine, and the
 *     "__MACOSX" copies made by macOS are skipped). Only that file is compiled
 *     and marked.
 *   - A submission that does not compile scores 0; the report lists the errors.
 *   - It builds every test tree itself, straight from Node objects with the
 *     right heights, and calls each method on it directly, so the tests of
 *     rotateRight, for example, do not depend on the student's insert. The
 *     methods that the README tells students to build on others (the rotations
 *     call updateHeight, rebalance calls the rotations, insert calls rebalance)
 *     do run the student's own versions of those, and the report says so when
 *     that may explain a failure.
 *   - A test case earns its marks only if every check in it is right.
 *   - If a method throws an exception that the README does not allow (anything
 *     but an IllegalArgumentException from insert for a key that is already in
 *     the tree), or calls System.exit, in any of its test cases, it scores 0
 *     for all of them.
 *   - A test case that runs for more than TIME_LIMIT_MS (5 seconds) scores 0.
 *   - The tests run in a separate JVM, so neither System.exit nor an infinite
 *     loop in a submission can stop the marker.
 *   - A package line is ignored, and anything the student's code prints is hidden.
 */

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

public class Marker {

    // ======================================================================
    //  Settings
    // ======================================================================

    /** The class that students submit, and the file it must be in. */
    static final String CLASS_NAME = "AVLTree";
    static final String FILE_NAME = CLASS_NAME + ".java";

    /** Each test case must finish within this many milliseconds. */
    static final long TIME_LIMIT_MS = 5000;

    /** Where the results go when several submissions are marked at once. */
    static final Path RESULTS_DIR = Paths.get("marking-results");

    // ======================================================================
    //  The seven methods that students write
    // ======================================================================

    /** Stands for the student's Node class in the parameter lists below. */
    static final class NodeParameter {
        private NodeParameter() {
        }
    }

    enum Spec {
        UPDATE_HEIGHT("updateHeight", "void updateHeight(Node node)", 2, NodeParameter.class),
        BALANCE_FACTOR("balanceFactor", "int balanceFactor(Node node)", 2, NodeParameter.class),
        ROTATE_RIGHT("rotateRight", "Node rotateRight(Node node)", 3, NodeParameter.class),
        ROTATE_LEFT("rotateLeft", "Node rotateLeft(Node node)", 3, NodeParameter.class),
        REBALANCE("rebalance", "Node rebalance(Node node)", 4, NodeParameter.class),
        INSERT("insert", "public void insert(int key)", 4, int.class),   // the provided method, which calls the student's insert(Node, int)
        CONTAINS("contains", "public boolean contains(int key)", 2, int.class);

        final String javaName;       // the method's name in AVLTree.java
        final String header;         // the method header the marker looks for
        final int marksPerTest;      // what each of its five test cases is worth
        final Class<?>[] params;

        Spec(String javaName, String header, int marksPerTest, Class<?>... params) {
            this.javaName = javaName;
            this.header = header;
            this.marksPerTest = marksPerTest;
            this.params = params;
        }

        /** "rotateRight(Node)" or "insert(int)": the name used in the report. */
        String title() {
            return javaName + (params[0] == NodeParameter.class ? "(Node)" : "(int)");
        }

        /** The student's other methods that this one relies on, as the README tells students to write it. */
        List<Spec> uses() {
            switch (this) {
                case ROTATE_RIGHT:
                case ROTATE_LEFT:
                    return List.of(UPDATE_HEIGHT);
                case REBALANCE:
                    return List.of(UPDATE_HEIGHT, BALANCE_FACTOR, ROTATE_RIGHT, ROTATE_LEFT);
                case INSERT:
                    return List.of(UPDATE_HEIGHT, BALANCE_FACTOR, ROTATE_RIGHT, ROTATE_LEFT, REBALANCE);
                default:
                    return List.of();
            }
        }
    }

    // ======================================================================
    //  TEST CASES: 5 per method, in the order of the README's Marking table
    //  (if you change a description here, change it there too). A test case
    //  earns its marks only if EVERY check in it is right.
    //
    //  Trees are written in level-order notation, as in the README. A key may
    //  carry a stored height, as in [40, 20:3, 60:5]; every other node gets
    //  the height that its children's stored heights give it. The expected
    //  results are not written here: the marker works them out with its own
    //  reference code (class Ref, near the end of this file). Random trees use
    //  fixed seeds, so every student gets the same trees.
    // ======================================================================

    static final String PERFECT_15 = "[8, 4, 12, 2, 6, 10, 14, 1, 3, 5, 7, 9, 11, 13, 15]";
    static final String TENS_15 = "[80, 40, 120, 20, 60, 100, 140, 10, 30, 50, 70, 90, 110, 130, 150]";
    static final String UNEVEN = "[40, 20, 60, 10, null, 50, 75, null, null, 45, 55, 70, 80,"
            + " null, null, null, null, null, null, null, 90]";

    static final RefNode AVL_31 = Ref.insertAll(Ref.randomKeys(31, 1, 99, 225));
    static final RefNode AVL_200 = Ref.insertAll(Ref.randomKeys(200, 1, 1000, 226));
    static final int[] RANDOM_1000 = Ref.randomKeys(1000, 1, 100_000, 227);

    static final List<TestCase> TESTS = buildTests();
    static final int TOTAL_MARKS = TESTS.stream().mapToInt(t -> t.marks).sum();

    static List<TestCase> buildTests() {
        List<TestCase> t = new ArrayList<>();

        add(t, Spec.UPDATE_HEIGHT, "a leaf: whatever its stored height was, it becomes 0",
                checks(updateHeight("[10]", 7), updateHeight("[10]", -1), updateHeight("[42]", 3)));
        add(t, Spec.UPDATE_HEIGHT, "a node with only one child, on the left or on the right",
                checks(updateHeight("[20, 10]", 0), updateHeight("[20, null, 30]", 5),
                        updateHeight("[50, 30, null, 20]", 0),
                        updateHeight("[10, null, 30, 20, 40, null, null, null, 50]", 1)));
        add(t, Spec.UPDATE_HEIGHT, "a node with two children, of equal and of different heights",
                checks(updateHeight("[20, 10, 30]", 0), updateHeight("[40, 20, 60, 10, 30]", 0),
                        updateHeight(UNEVEN, 1), updateHeight("[4, 2, 6, 1, 3, 5, 7]", 9)));
        add(t, Spec.UPDATE_HEIGHT, "uses the heights stored in the children, without walking further down the tree",
                checks(updateHeight("[40, 20:3, 60:5]", 0), updateHeight("[40, 20:9]", 1),
                        updateHeight("[40, null, 60:4]", 0), updateHeight("[40, 20:2, 60:2]", 0)));
        add(t, Spec.UPDATE_HEIGHT, "every node of a 31-node AVL tree, from the leaves up",
                checks(updateHeightEverywhere(AVL_31, 99)));

        add(t, Spec.BALANCE_FACTOR, "null, a leaf, and a node with one child",
                checks(balanceFactorOfNull(), balanceFactor("[10]"), balanceFactor("[20, 10]"),
                        balanceFactor("[20, null, 30]")));
        add(t, Spec.BALANCE_FACTOR, "one side two levels taller than the other (+2 and -2)",
                checks(balanceFactor("[30, 20, null, 10]"), balanceFactor("[10, null, 20, null, 30]"),
                        balanceFactor("[50, 30, 60, 20, 40, null, null, 10]"),
                        balanceFactor("[20, 10, 40, null, null, 30, 50, null, null, null, 60]")));
        add(t, Spec.BALANCE_FACTOR, "two children: balanced, or one side taller by 1",
                checks(balanceFactor("[20, 10, 30]"), balanceFactor("[40, 20, 60, 10, 30]"),
                        balanceFactor("[40, 20, 60, null, null, 50, 70]"), balanceFactor(PERFECT_15)));
        add(t, Spec.BALANCE_FACTOR, "uses the heights stored in the children",
                checks(balanceFactor("[40, 20:4, 60:1]"), balanceFactor("[40, 20:0, 60:6]"),
                        balanceFactor("[40, 20:2]"), balanceFactor("[40, null, 60:3]")));
        add(t, Spec.BALANCE_FACTOR, "every node of a 31-node AVL tree, and of a chain",
                all(balanceFactorEverywhere(AVL_31), balanceFactorEverywhere(Ref.parse("[1, null, 2, null, 3, null, 4]"))));

        String[] right1 = {"[30, 20, null, 10]", "[30, 20, 40, 10]"};
        String[] right2 = {"[50, 30, 60, 20, 40]", "[50, 30, null, 20, 40]", "[50, 30, 60, null, 40]"};
        String[] right3 = {"[80, 40, 90, 20, 60, null, 95, 10, 30, 50]", PERFECT_15};
        add(t, Spec.ROTATE_RIGHT, "links: three nodes in a line, and the same with an extra right child",
                rotations(Spec.ROTATE_RIGHT, false, right1));
        add(t, Spec.ROTATE_RIGHT, "links: child's right subtree moves across to become node's left subtree",
                rotations(Spec.ROTATE_RIGHT, false, right2));
        add(t, Spec.ROTATE_RIGHT, "links: bigger trees (the subtrees below must keep their shape)",
                rotations(Spec.ROTATE_RIGHT, false, right3));
        add(t, Spec.ROTATE_RIGHT, "heights: the trees of test cases 1 and 2",
                all(rotations(Spec.ROTATE_RIGHT, true, right1), rotations(Spec.ROTATE_RIGHT, true, right2)));
        add(t, Spec.ROTATE_RIGHT, "heights: the trees of test case 3 (node must be updated before child)",
                rotations(Spec.ROTATE_RIGHT, true, right3));

        String[] left1 = {"[10, null, 20, null, 30]", "[10, 5, 20, null, null, null, 30]"};
        String[] left2 = {"[20, 10, 40, null, null, 30, 50]", "[20, null, 40, 30, 50]", "[20, 10, 40, null, null, 30]"};
        String[] left3 = {"[20, 10, 60, 5, null, 40, 80, null, null, 30, null, 70, 90]", PERFECT_15};
        add(t, Spec.ROTATE_LEFT, "links: three nodes in a line, and the same with an extra left child",
                rotations(Spec.ROTATE_LEFT, false, left1));
        add(t, Spec.ROTATE_LEFT, "links: child's left subtree moves across to become node's right subtree",
                rotations(Spec.ROTATE_LEFT, false, left2));
        add(t, Spec.ROTATE_LEFT, "links: bigger trees (the subtrees below must keep their shape)",
                rotations(Spec.ROTATE_LEFT, false, left3));
        add(t, Spec.ROTATE_LEFT, "heights: the trees of test cases 1 and 2",
                all(rotations(Spec.ROTATE_LEFT, true, left1), rotations(Spec.ROTATE_LEFT, true, left2)));
        add(t, Spec.ROTATE_LEFT, "heights: the trees of test case 3 (node must be updated before child)",
                rotations(Spec.ROTATE_LEFT, true, left3));

        add(t, Spec.REBALANCE, "no rotation needed (balance factor -1, 0 or +1): the same node comes back, with its height up to date",
                checks(rebalance("[10]", 3), rebalance("[20, 10, 30]", 0), rebalance("[30, 20, 40, 10]", 0),
                        rebalance("[20, 10, 30, null, null, null, 40]", 7)));
        add(t, Spec.REBALANCE, "Left-Left: one right rotation",
                checks(rebalance("[30, 20, null, 10]", 1), rebalance("[50, 30, 60, 20, 40, null, null, 10]", 2)));
        add(t, Spec.REBALANCE, "Right-Right: one left rotation",
                checks(rebalance("[10, null, 20, null, 30]", 1),
                        rebalance("[20, 10, 40, null, null, 30, 50, null, null, null, 60]", 2)));
        add(t, Spec.REBALANCE, "Left-Right: a left rotation of the left child, then a right rotation",
                checks(rebalance("[30, 10, null, null, 20]", 1),
                        rebalance("[50, 30, 60, 20, 40, null, null, null, null, 35]", 2)));
        add(t, Spec.REBALANCE, "Right-Left: a right rotation of the right child, then a left rotation",
                checks(rebalance("[10, null, 30, 20]", 1), rebalance("[20, 10, 40, null, null, 30, 50, null, 35]", 2)));

        add(t, Spec.INSERT, "inserts that need no rotation (the first one into an empty tree)",
                checks(inserts(42), inserts(20, 10), inserts(2, 1, 3), inserts(50, 30, 70, 20, 40, 60, 80)));
        add(t, Spec.INSERT, "single rotations (Left-Left and Right-Right), at the root and lower down",
                checks(inserts(30, 20, 10), inserts(10, 20, 30), inserts(50, 30, 70, 20, 10), inserts(50, 30, 70, 80, 90)));
        add(t, Spec.INSERT, "double rotations (Left-Right and Right-Left), at the root and lower down",
                checks(inserts(30, 10, 20), inserts(10, 30, 20), inserts(50, 30, 70, 10, 20), inserts(50, 30, 70, 80, 75)));
        add(t, Spec.INSERT, "a key that is already in the tree: IllegalArgumentException, and the tree is unchanged",
                checks(duplicates(new int[]{7}, 7), duplicates(new int[]{50, 30, 70, 20, 40}, 30, 50, 20, 40, 70)));
        add(t, Spec.INSERT, "many keys: 1 to 127 in increasing and in decreasing order, and 1,000 random keys",
                checks(insertMany("1 to 127, in increasing order", range(1, 127), true),
                        insertMany("127 down to 1", reversed(range(1, 127)), true),
                        insertMany("1,000 random keys", RANDOM_1000, false)));

        add(t, Spec.CONTAINS, "empty tree and a single node",
                all(find("[]", 7), find("[42]", 42, 41, 43)));
        add(t, Spec.CONTAINS, "keys at every level of a 15-node tree (root, inner nodes and leaves)",
                find(PERFECT_15, 8, 4, 12, 2, 6, 10, 14, 1, 3, 5, 7, 9, 11, 13, 15, 0, 16));
        add(t, Spec.CONTAINS, "keys that are not in the tree: smaller than all, larger than all, and between two keys",
                find(TENS_15, 5, 155, 15, 85, 145, 65, 80, 10, 150));
        add(t, Spec.CONTAINS, "negative keys and zero",
                find("[0, -50, 50, -75, -25, 25, 75]", 0, -75, -25, 75, -1, 1, -100, 100, -30));
        add(t, Spec.CONTAINS, "a 200-key AVL tree: every key in it, and 200 keys that are not",
                checks(findAll(AVL_200, "a 200-key AVL tree", absentKeys(AVL_200, 200, 1, 1000, 228))));

        return Collections.unmodifiableList(t);
    }

    static void add(List<TestCase> tests, Spec spec, String description, List<Check> checks) {
        int number = 1;
        for (TestCase other : tests) {
            if (other.spec == spec) number++;
        }
        tests.add(new TestCase(tests.size(), spec, number, description, checks));
    }

    static List<Check> checks(Check... checks) {
        return Arrays.asList(checks);
    }

    @SafeVarargs
    static List<Check> all(List<Check>... groups) {
        List<Check> checks = new ArrayList<>();
        for (List<Check> g : groups) checks.addAll(g);
        return checks;
    }

    static List<TestCase> testsOf(Spec spec) {
        List<TestCase> result = new ArrayList<>();
        for (TestCase t : TESTS) {
            if (t.spec == spec) result.add(t);
        }
        return result;
    }

    static int maxMarks(Spec spec) {
        int sum = 0;
        for (TestCase t : testsOf(spec)) sum += t.marks;
        return sum;
    }

    // ----------------------------------------------------------------------
    //  The kinds of check. Each one builds the trees it needs, calls one of
    //  the student's methods and returns null (right) or what went wrong.
    // ----------------------------------------------------------------------

    /** updateHeight(root) on the tree, after the root's stored height has been set to stored. */
    static Check updateHeight(String tree, int stored) {
        RefNode expected = Ref.parse(tree);
        RefNode input = Ref.copy(expected);
        input.height = stored;
        return new Check("updateHeight(" + input.key + ") on " + Ref.format(input, true), s -> {
            Object t = s.newTree(input);
            s.call(Spec.UPDATE_HEIGHT, t, s.root(t));
            return s.compare(s.root(t), expected, true);
        });
    }

    /** updateHeight on every node of the tree, children before parents, after every stored height has been set to stored. */
    static Check updateHeightEverywhere(RefNode tree, int stored) {
        RefNode input = Ref.copy(tree);
        for (RefNode n : Ref.nodes(input)) n.height = stored;
        return new Check("updateHeight on every node of " + Ref.format(input, false) + ", children before parents"
                + " (every stored height starts at " + stored + ")", s -> {
            Object t = s.newTree(input);
            for (Object node : s.postOrder(t)) s.call(Spec.UPDATE_HEIGHT, t, node);
            return s.compare(s.root(t), tree, true);
        });
    }

    static Check balanceFactorOfNull() {
        return new Check("balanceFactor(null)", s -> {
            Object answer = s.call(Spec.BALANCE_FACTOR, s.newTree(null), (Object) null);
            return sameInt(0, answer) ? null : "expected 0, got " + show(answer);
        });
    }

    /** balanceFactor(root) on the tree. */
    static Check balanceFactor(String tree) {
        RefNode ref = Ref.parse(tree);
        return balanceFactorAt(ref, ref.key, Ref.format(ref, true));
    }

    /** balanceFactor at every node of the tree. */
    static List<Check> balanceFactorEverywhere(RefNode tree) {
        List<Check> checks = new ArrayList<>();
        String shown = Ref.format(tree, true);
        for (RefNode n : Ref.nodes(tree)) checks.add(balanceFactorAt(tree, n.key, shown));
        return checks;
    }

    /** balanceFactor(the node with this key), called twice: both answers must be right and the tree unchanged. */
    static Check balanceFactorAt(RefNode tree, int key, String shown) {
        int expected = Ref.balance(Ref.find(tree, key));
        return new Check("balanceFactor(" + key + ") on " + shown, s -> {
            Object t = s.newTree(tree);
            Object node = s.find(t, key);
            for (int k = 1; k <= 2; k++) {
                Object answer = s.call(Spec.BALANCE_FACTOR, t, node);
                if (!sameInt(expected, answer)) {
                    return k == 1 ? "expected " + expected + ", got " + show(answer)
                            : "the first call returned " + expected + " (right), but the second call returned " + show(answer);
                }
                String changed = s.changedTree(t, tree);
                if (changed != null) {
                    return "returned the right answer, but changed the tree to " + changed
                            + " (balanceFactor must not change anything)";
                }
            }
            return null;
        });
    }

    /** One rotation check per tree, at the root. With heights false only the keys and links are checked. */
    static List<Check> rotations(Spec spec, boolean heights, String... trees) {
        List<Check> checks = new ArrayList<>();
        for (String tree : trees) checks.add(rotation(spec, tree, heights));
        return checks;
    }

    static Check rotation(Spec spec, String tree, boolean heights) {
        RefNode input = Ref.parse(tree);
        RefNode expected = spec == Spec.ROTATE_RIGHT ? Ref.rotateRight(Ref.copy(input)) : Ref.rotateLeft(Ref.copy(input));
        return new Check(spec.javaName + "(" + input.key + ") on " + Ref.format(input, heights), s -> {
            Object t = s.newTree(input);
            Object result = s.call(spec, t, s.root(t));
            if (result == null) {
                return "returned null; it should return the new top node of the subtree, " + expected.key;
            }
            String links = s.compare(result, expected, false);
            if (!heights || links != null) {
                return links == null ? null : heights ? "the links are wrong, so the heights cannot be right (" + links + ")" : links;
            }
            return s.compare(result, expected, true);
        });
    }

    /** rebalance(root) on the tree, after the root's stored height has been set to stored (out of date). */
    static Check rebalance(String tree, int stored) {
        RefNode input = Ref.parse(tree);
        input.height = stored;
        RefNode expected = Ref.rebalance(Ref.copy(input));
        return new Check("rebalance(" + input.key + ") on " + Ref.format(input, true), s -> {
            Object t = s.newTree(input);
            Object result = s.call(Spec.REBALANCE, t, s.root(t));
            if (result == null) {
                return "returned null; it should return the top node of the subtree, " + expected.key;
            }
            return s.compare(result, expected, true);
        });
    }

    /** Inserts the keys into an empty tree; the result must be exactly the reference tree, heights included. */
    static Check inserts(int... keys) {
        RefNode expected = Ref.insertAll(keys);
        return new Check("insert " + listKeys(keys) + " into an empty tree", s -> {
            Object t = s.newTree(null);
            for (int key : keys) s.call(Spec.INSERT, t, key);
            return s.compare(s.root(t), expected, true);
        });
    }

    /** Inserts the keys, then each key in again: every one must throw IllegalArgumentException and change nothing. */
    static Check duplicates(int[] keys, int... again) {
        return new Check("insert " + listKeys(keys) + ", then " + listKeys(again) + " again", s -> {
            Object t = s.newTree(null);
            for (int key : keys) s.call(Spec.INSERT, t, key);
            RefNode before;
            try {
                before = s.read(s.root(t));
            } catch (NotATree e) {
                return "before the repeated keys, the tree is already broken: " + e.getMessage();
            }
            for (int key : again) {
                try {
                    s.call(Spec.INSERT, t, key);
                } catch (StudentException e) {
                    if (!(e.thrown instanceof IllegalArgumentException)) throw e;   // any other exception is unexpected
                    String changed = s.changedTree(t, before);
                    if (changed != null) {
                        return "insert(" + key + ") threw an IllegalArgumentException (right), but it changed the tree from "
                                + Ref.format(before, true) + " to " + changed;
                    }
                    continue;
                }
                return "insert(" + key + ") did not throw an IllegalArgumentException, although " + key + " was already in the tree";
            }
            return null;
        });
    }

    /**
     * Inserts many keys into an empty tree. If exact, the result must be the reference tree; otherwise it
     * must hold exactly the inserted keys in BST order and be a valid AVL tree with correct heights.
     */
    static Check insertMany(String what, int[] keys, boolean exact) {
        RefNode expected = Ref.insertAll(keys);
        List<Integer> sorted = Ref.inorder(expected);
        return new Check("insert " + what + " into an empty tree", s -> {
            Object t = s.newTree(null);
            for (int key : keys) s.call(Spec.INSERT, t, key);
            if (exact) return s.compare(s.root(t), expected, true);
            RefNode actual;
            try {
                actual = s.read(s.root(t));
            } catch (NotATree e) {
                return "afterwards it is not a proper tree: " + e.getMessage();
            }
            String keysProblem = Ref.keysProblem(sorted, Ref.inorder(actual));
            return keysProblem != null ? keysProblem : Ref.avlProblem(actual);
        });
    }

    /** contains(target) on the tree, one check per target, each called twice: both answers right and the tree unchanged. */
    static List<Check> find(String tree, int... targets) {
        RefNode ref = Ref.parse(tree);
        List<Check> checks = new ArrayList<>();
        for (int target : targets) {
            boolean expected = Ref.find(ref, target) != null;
            checks.add(new Check("contains(" + target + ") on " + Ref.format(ref, false), s -> {
                Object t = s.newTree(ref);
                for (int k = 1; k <= 2; k++) {
                    Object answer = s.call(Spec.CONTAINS, t, target);
                    if (!Boolean.valueOf(expected).equals(answer)) {
                        return k == 1 ? "expected " + expected + ", got " + show(answer)
                                : "the first call returned " + expected + " (right), but the second call returned " + show(answer);
                    }
                    String changed = s.changedTree(t, ref);
                    if (changed != null) {
                        return "returned the right answer, but changed the tree to " + changed + " (contains must not change the tree)";
                    }
                }
                return null;
            }));
        }
        return checks;
    }

    /** contains on one big tree: every key in it, then every key in absent; the tree must never change. */
    static Check findAll(RefNode tree, String what, int[] absent) {
        List<Integer> present = Ref.inorder(tree);
        return new Check("contains on " + what + ": each of its " + present.size() + " keys, and "
                + absent.length + " keys that are not in it", s -> {
            Object t = s.newTree(tree);
            for (int pass = 0; pass < 2; pass++) {
                List<Integer> keys = pass == 0 ? present : Arrays.stream(absent).boxed().collect(Collectors.toList());
                boolean expected = pass == 0;
                for (int key : keys) {
                    Object answer = s.call(Spec.CONTAINS, t, key);
                    if (!Boolean.valueOf(expected).equals(answer)) {
                        return "contains(" + key + ") returned " + show(answer) + ", but " + key
                                + (expected ? " is in the tree" : " is not in the tree");
                    }
                    if (s.changedTree(t, tree) != null) {
                        return "contains(" + key + ") changed the tree (contains must not change the tree)";
                    }
                }
            }
            return null;
        });
    }

    /** count keys from lo to hi that are not in the tree, picked at random (the seed fixes them). */
    static int[] absentKeys(RefNode tree, int count, int lo, int hi, long seed) {
        Set<Integer> present = new HashSet<>(Ref.inorder(tree));
        Random random = new Random(seed);
        Set<Integer> chosen = new LinkedHashSet<>();
        while (chosen.size() < count) {
            int key = lo + random.nextInt(hi - lo + 1);
            if (!present.contains(key)) chosen.add(key);
        }
        return chosen.stream().mapToInt(Integer::intValue).toArray();
    }

    static int[] range(int first, int last) {
        return IntStream.rangeClosed(first, last).toArray();
    }

    static int[] reversed(int[] keys) {
        int[] r = new int[keys.length];
        for (int i = 0; i < keys.length; i++) r[i] = keys[keys.length - 1 - i];
        return r;
    }

    /** "10, 20, 30", or "1, 2, 3, ..., 127 (127 keys)" for a long list. */
    static String listKeys(int[] keys) {
        if (keys.length <= 12) return Arrays.stream(keys).mapToObj(String::valueOf).collect(Collectors.joining(", "));
        return keys[0] + ", " + keys[1] + ", " + keys[2] + ", ..., " + keys[keys.length - 1] + " (" + keys.length + " keys)";
    }

    /** A returned number, compared by value, so a long or short result is fine too. */
    static boolean sameInt(int expected, Object actual) {
        return (actual instanceof Integer || actual instanceof Long || actual instanceof Short || actual instanceof Byte)
                && ((Number) actual).longValue() == expected;
    }

    // ======================================================================
    //  Main
    // ======================================================================

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals(WORKER_FLAG)) {
            workerMain(args);           // internal: this is the separate JVM that runs the tests
            return;
        }
        if (args.length == 0 || args[0].startsWith("-")) {
            printUsage();
            System.exit(args.length == 0 ? 1 : 0);
        }
        List<Path> submissions = new ArrayList<>();
        for (String arg : args) {
            Path p = Paths.get(arg);
            if (!Files.exists(p)) {
                System.err.println("Not found: " + arg);
                System.exit(1);
            }
            List<Path> zips = Files.isDirectory(p) ? zipsIn(p) : Collections.<Path>emptyList();
            if (zips.isEmpty()) {
                submissions.add(p);     // a zip, a .java file, or an unzipped submission folder
            } else {
                submissions.addAll(zips);
            }
        }
        if (ToolProvider.getSystemJavaCompiler() == null) {
            System.err.println("No Java compiler found. Run the marker with a JDK (version 11 or newer), not a JRE.");
            System.exit(1);
        }
        checkWorkerJvm();
        if (submissions.size() == 1) {
            for (String line : mark(submissions.get(0)).report) System.out.println(line);
        } else {
            markMany(submissions);
        }
    }

    static void printUsage() {
        System.out.println("Usage:");
        System.out.println("  java Marker student1-submission.zip   mark one submission and print its report");
        System.out.println("  java Marker submissions/              mark every .zip file in a folder");
        System.out.println("  java Marker a.zip b.zip ...           mark several submissions");
        System.out.println();
        System.out.println("A submission can also be an " + FILE_NAME + " file or an unzipped folder.");
        System.out.println("With several submissions, the results go to " + RESULTS_DIR + File.separator
                + " (grades.csv, and one report per submission).");
    }

    /** The .zip files directly inside a folder, in alphabetical order. */
    static List<Path> zipsIn(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> Files.isRegularFile(f) && f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                    .sorted(Comparator.comparing(Path::toString))
                    .collect(Collectors.toList());
        }
    }

    /** Marks several submissions: one line each on the screen, plus grades.csv and a report per submission. */
    static void markMany(List<Path> submissions) throws IOException {
        Path reportDir = RESULTS_DIR.resolve("reports");
        Files.createDirectories(reportDir);
        Path csvFile = RESULTS_DIR.resolve("grades.csv");
        System.out.println("Marking " + submissions.size() + " submissions ...");
        int sum = 0;
        Set<String> usedIds = new HashSet<>();
        try (BufferedWriter csv = Files.newBufferedWriter(csvFile, StandardCharsets.UTF_8)) {
            List<String> header = new ArrayList<>(List.of("submission"));
            for (Spec spec : Spec.values()) header.add(spec.javaName);
            header.addAll(List.of("total", "out_of", "percent", "notes"));
            csv.write(String.join(",", header));
            csv.newLine();

            for (Path submission : submissions) {
                Result r = mark(submission);
                String id = r.id;
                for (int n = 2; !usedIds.add(id); n++) id = r.id + "-" + n;   // two submissions with the same name
                Files.write(reportDir.resolve(safeFileName(id) + ".txt"), r.report, StandardCharsets.UTF_8);
                sum += r.total();

                List<String> row = new ArrayList<>(List.of(id));
                for (Spec spec : Spec.values()) row.add(String.valueOf(r.marks.getOrDefault(spec, 0)));
                row.add(String.valueOf(r.total()));
                row.add(String.valueOf(TOTAL_MARKS));
                row.add(String.format(Locale.ROOT, "%.1f", 100.0 * r.total() / TOTAL_MARKS));
                row.add(String.join("; ", r.notes));
                csv.write(row.stream().map(Marker::csvField).collect(Collectors.joining(",")));
                csv.newLine();
                csv.flush();

                System.out.println(String.format("  %-40s %3d / %d%s", id, r.total(), TOTAL_MARKS,
                        r.notes.isEmpty() ? "" : "   " + String.join("; ", r.notes)));
            }
        }
        System.out.println();
        System.out.println(String.format(Locale.ROOT, "Done. Average: %.1f / %d", (double) sum / submissions.size(), TOTAL_MARKS));
        System.out.println("Grades:  " + csvFile);
        System.out.println("Reports: " + reportDir + File.separator);
    }

    // ======================================================================
    //  Marking one submission
    // ======================================================================

    /** Marks one submission. Never throws: every problem ends up in the report. */
    static Result mark(Path submission) {
        Result r = new Result(submissionId(submission));
        r.report.add("Assignment: AVL Trees - marking report");
        r.report.add("Submission:  " + submission);
        Path workDir = null;
        try {
            Found found = findSource(submission);
            r.report.add("Marked file: " + found.where);
            for (String note : found.notes) {
                r.report.add("Note:        " + note);
                r.notes.add(note);
            }

            workDir = Files.createTempDirectory("marker-");
            Path classDir = Files.createDirectory(workDir.resolve("classes"));
            Compiled compiled = compile(decode(found.bytes), classDir);
            if (!compiled.errors.isEmpty()) {
                r.report.add("Compiles:    NO, so the submission scores 0.");
                r.report.add("");
                r.report.add("Compiler errors:");
                for (String error : compiled.errors) r.report.add("    " + error);
                if (!compiled.classNames.isEmpty() && !compiled.classNames.contains(CLASS_NAME)) {
                    r.report.add("    (The class must be named " + CLASS_NAME + "; this file declares "
                            + String.join(", ", compiled.classNames) + ".)");
                }
                r.notes.add("does not compile");
                return finish(r);
            }
            if (!compiled.packageName.isEmpty()) {
                r.report.add("Note:        the line \"package " + compiled.packageName + ";\" was ignored");
                r.notes.add("package line ignored");
            }
            Path classFile = classDir.resolve(compiled.className.replace('.', File.separatorChar) + ".class");
            if (!Files.isRegularFile(classFile)) {
                r.report.add("Compiles:    yes, but there is no class named " + CLASS_NAME
                        + (compiled.classNames.isEmpty() ? "" : " (found: " + String.join(", ", compiled.classNames) + ")")
                        + ", so the submission scores 0.");
                r.notes.add("no class named " + CLASS_NAME);
                return finish(r);
            }
            r.report.add("Compiles:    yes");
            r.report.add("");
            r.report.add("Trees are written in level order, as in the README: 20:1 is the key 20 with a stored height of 1.");
            r.report.add("");

            RunResult run = runTests(workDir, classDir, compiled.className);
            if (run.setupProblem != null) {
                r.report.add("The marker could not test this submission: " + run.setupProblem);
                r.report.add("Every test case scores 0.");
                r.report.add("");
                r.notes.add("could not be tested: " + run.setupProblem);
                for (Spec spec : Spec.values()) r.marks.put(spec, 0);
                addSummary(r, Collections.<Spec, String>emptyMap());
            } else {
                addResults(r, run.outcomes);
            }
        } catch (Problem p) {
            r.report.add(p.getMessage());
            r.notes.add(p.note);
        } catch (Throwable e) {
            r.report.add("");
            r.report.add("MARKER ERROR: the marker could not finish this submission (" + e + ").");
            r.report.add("This is not the student's fault: mark this submission by hand.");
            r.notes.add("MARKER ERROR, mark by hand: " + oneLine(e.toString()));
        } finally {
            deleteQuietly(workDir);
        }
        return finish(r);
    }

    /** The report shows at most this many problems per test case. */
    static final int MAX_DETAILS = 3;

    /** The per-method part of the report: every test case, what went wrong, and the marks. */
    static void addResults(Result r, Map<Integer, TestOutcome> outcomes) {
        Map<Spec, String> crashes = new EnumMap<>(Spec.class);
        List<String> exited = new ArrayList<>();
        Map<String, List<String>> threw = new LinkedHashMap<>();   // exception -> the methods that threw it
        for (Spec spec : Spec.values()) {
            List<TestCase> tests = testsOf(spec);
            int passedMarks = 0;
            String crash = null;
            Set<String> timedOut = new LinkedHashSet<>();
            boolean missing = false;
            boolean markerError = false;
            for (TestCase t : tests) {
                TestOutcome o = outcomes.get(t.index);
                if (o.passed()) passedMarks += t.marks;
                if (crash == null) crash = o.crashName;
                if (o.timedOut) timedOut.add(String.valueOf(t.number));
                missing |= o.missing;
                markerError |= o.markerError;
            }
            int marks = crash == null ? passedMarks : 0;
            r.marks.put(spec, marks);

            r.report.add(padRight(spec.title(), 60) + marks + " / " + maxMarks(spec));
            boolean saidMissing = false;
            for (TestCase t : tests) {
                TestOutcome o = outcomes.get(t.index);
                int earned = crash == null && o.passed() ? t.marks : 0;
                r.report.add(String.format("  %2d  %-7s  %d/%d  %s", t.number, o.status(), earned, t.marks, t.description));
                if (o.missing && saidMissing) continue;   // "method not found" once is enough
                saidMissing |= o.missing;
                List<String> details = o.details();
                for (int i = 0; i < details.size() && i < MAX_DETAILS; i++) {
                    r.report.add("                    " + shorten(details.get(i), 500));
                }
                if (details.size() > MAX_DETAILS) {
                    int more = details.size() - MAX_DETAILS;
                    r.report.add("                    ... and " + more + " more " + (more == 1 ? "problem" : "problems") + " in this test case");
                }
            }
            if (crash != null) {
                r.report.add("      => " + spec.title() + (crash.equals(EXIT) ? " stopped the test JVM (System.exit?)"
                        : " threw an unexpected exception (" + crash + ")")
                        + ", so it scores 0 for all " + tests.size() + " of its test cases.");
                crashes.put(spec, crash);
                if (crash.equals(EXIT)) exited.add(spec.javaName);
                else threw.computeIfAbsent(crash, k -> new ArrayList<>()).add(spec.javaName);
            }
            if (marks < maxMarks(spec)) {
                List<String> weak = new ArrayList<>();
                for (Spec used : spec.uses()) {
                    Integer m = r.marks.get(used);
                    if (m != null && m < maxMarks(used)) weak.add(used.javaName);
                }
                if (!weak.isEmpty()) {
                    r.report.add("      Note: " + spec.javaName + " relies on " + String.join(", ", weak)
                            + ", which also lost marks above; fixing " + (weak.size() == 1 ? "that method" : "those methods")
                            + " may fix some of these failures too.");
                }
            }
            if (missing) r.notes.add(spec.javaName + " not found");
            if (!timedOut.isEmpty()) r.notes.add(spec.javaName + " ran out of time (test " + String.join(", ", timedOut) + ")");
            if (markerError) r.notes.add("MARKER ERROR in " + spec.javaName + ", check by hand");
            r.report.add("");
        }
        for (Map.Entry<String, List<String>> e : threw.entrySet()) {
            r.notes.add("unexpected " + e.getKey() + " in " + String.join(", ", e.getValue()));
        }
        if (!exited.isEmpty()) r.notes.add("System.exit in " + String.join(", ", exited));
        addSummary(r, crashes);
    }

    static void addSummary(Result r, Map<Spec, String> crashes) {
        r.report.add("Summary");
        for (Spec spec : Spec.values()) {
            String crash = crashes.get(spec);
            String why = crash == null ? "" : crash.equals(EXIT) ? "   stopped the test JVM (System.exit?)"
                    : "   unexpected exception (" + crash + ")";
            r.report.add(String.format("  %-20s %3d / %d%s", spec.title(), r.marks.getOrDefault(spec, 0), maxMarks(spec), why));
        }
    }

    static Result finish(Result r) {
        r.report.add("");
        r.report.add(String.format(Locale.ROOT, "FINAL GRADE: %d / %d (%.1f%%)",
                r.total(), TOTAL_MARKS, 100.0 * r.total() / TOTAL_MARKS));
        return r;
    }

    /** "student1-submission" for student1-submission.zip; the file or folder name otherwise. */
    static String submissionId(Path submission) {
        Path name = submission.toAbsolutePath().normalize().getFileName();
        String s = name == null ? submission.toString() : name.toString();
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".zip")) return s.substring(0, s.length() - 4);
        return s;
    }

    // ======================================================================
    //  Finding AVLTree.java in a submission
    // ======================================================================

    static final Pattern DECLARES_CLASS = Pattern.compile("\\bclass\\s+" + CLASS_NAME + "\\b");
    static final int MAX_SOURCE_BYTES = 2_000_000;

    static Found findSource(Path submission) throws IOException, Problem {
        if (Files.isDirectory(submission)) return findInFolder(submission);
        String name = submission.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(".java")) {
            Found f = new Found(slashes(submission), Files.readAllBytes(submission));
            if (!name.equals(FILE_NAME)) f.notes.add("the file is named " + name + "; it was marked as " + FILE_NAME);
            return f;
        }
        return findInZip(submission);   // anything else should be a zip file
    }

    static Found findInZip(Path zip) throws IOException, Problem {
        IOException firstError = null;
        for (Charset names : List.of(StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1)) {   // file names in a zip: UTF-8, or an older encoding
            Map<String, byte[]> javaFiles = new TreeMap<>();
            List<String> allFiles = new ArrayList<>();
            try (ZipFile zf = new ZipFile(zip.toFile(), names)) {
                Enumeration<? extends ZipEntry> entries = zf.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    if (e.isDirectory() || isJunk(e.getName())) continue;
                    allFiles.add(e.getName());
                    if (e.getName().toLowerCase(Locale.ROOT).endsWith(".java")) {
                        try (InputStream in = zf.getInputStream(e)) {
                            javaFiles.put(e.getName(), readAtMost(in, MAX_SOURCE_BYTES));
                        }
                    }
                }
            } catch (ZipException | IllegalArgumentException e) {
                if (firstError == null) firstError = e instanceof IOException ? (IOException) e : new IOException(e.getMessage(), e);
                continue;
            }
            return choose(javaFiles, allFiles, " (in the zip)");
        }
        String why = firstError.getMessage() != null ? firstError.getMessage() : firstError.toString();
        throw new Problem("The submission could not be opened as a zip file (" + why + "), so it scores 0.",
                "not a readable zip file");
    }

    static Found findInFolder(Path folder) throws IOException, Problem {
        Map<String, byte[]> javaFiles = new TreeMap<>();
        List<String> allFiles = new ArrayList<>();
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(folder)) {
            paths = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        }
        for (Path p : paths) {
            String relative = slashes(folder.relativize(p));
            if (isJunk(relative)) continue;
            allFiles.add(relative);
            if (relative.toLowerCase(Locale.ROOT).endsWith(".java")) {
                try (InputStream in = Files.newInputStream(p)) {
                    javaFiles.put(relative, readAtMost(in, MAX_SOURCE_BYTES));
                }
            }
        }
        return choose(javaFiles, allFiles, " (in " + slashes(folder) + ")");
    }

    /**
     * Picks the file to mark: one named AVLTree.java; failing that, one named like it in another case;
     * failing that, a .java file that declares class AVLTree. The least deeply nested one wins.
     */
    static Found choose(Map<String, byte[]> javaFiles, List<String> allFiles, String where) throws Problem {
        List<String> group = new ArrayList<>();
        String reason = null;
        for (String path : javaFiles.keySet()) {
            if (baseName(path).equals(FILE_NAME)) group.add(path);
        }
        if (group.isEmpty()) {
            for (String path : javaFiles.keySet()) {
                if (baseName(path).equalsIgnoreCase(FILE_NAME)) group.add(path);
            }
            reason = "its name is " + FILE_NAME + " in a different case";
        }
        if (group.isEmpty()) {
            for (Map.Entry<String, byte[]> e : javaFiles.entrySet()) {
                if (DECLARES_CLASS.matcher(decode(e.getValue())).find()) group.add(e.getKey());
            }
            reason = "it declares class " + CLASS_NAME;
        }
        if (group.isEmpty()) {
            String contents = allFiles.isEmpty() ? "nothing" : String.join(", ", allFiles.subList(0, Math.min(15, allFiles.size())))
                    + (allFiles.size() > 15 ? ", ... (" + allFiles.size() + " files)" : "");
            throw new Problem("No " + FILE_NAME + " was found in the submission, so it scores 0.\n"
                    + "The submission contains: " + contents, "no " + FILE_NAME + " found");
        }
        group.sort(Comparator.comparingInt((String p) -> p.split("/").length).thenComparing(Comparator.<String>naturalOrder()));
        String chosen = group.get(0);
        Found f = new Found(chosen + where, javaFiles.get(chosen));
        if (!baseName(chosen).equals(FILE_NAME)) {
            f.notes.add("there is no file named " + FILE_NAME + "; marked " + chosen + " because " + reason);
        }
        if (group.size() > 1) {
            f.notes.add(group.size() + " candidate files (" + String.join(", ", group) + "); marked " + chosen);
        }
        return f;
    }

    /** Files that are not part of the submission: macOS zip leftovers. */
    static boolean isJunk(String path) {
        for (String part : path.split("/")) {
            if (part.equals("__MACOSX") || part.startsWith("._") || part.equals(".DS_Store")) return true;
        }
        return false;
    }

    static String baseName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    static byte[] readAtMost(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0 && out.size() < max) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    /** The source text. Drops the byte-order mark that some Windows editors add, and reads UTF-16 files too. */
    static String decode(byte[] bytes) {
        if (bytes.length >= 2 && ((bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xFE) || (bytes[0] == (byte) 0xFE && bytes[1] == (byte) 0xFF))) {
            return new String(bytes, StandardCharsets.UTF_16);
        }
        String s = new String(bytes, StandardCharsets.UTF_8);
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    // ======================================================================
    //  Compiling (in memory, whatever the file was called)
    // ======================================================================

    static Compiled compile(String source, Path classDir) throws IOException {
        Compiled result = new Compiled();
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavaFileObject unit = new SimpleJavaFileObject(URI.create("string:///" + FILE_NAME), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        try (StandardJavaFileManager files = javac.getStandardFileManager(diagnostics, Locale.ENGLISH, StandardCharsets.UTF_8)) {
            files.setLocation(StandardLocation.CLASS_OUTPUT, List.of(classDir.toFile()));
            files.setLocation(StandardLocation.CLASS_PATH, List.of(classDir.toFile()));   // see nothing else on the disk
            JavacTask task = (JavacTask) javac.getTask(null, files, diagnostics,
                    List.of("-g", "-proc:none", "-nowarn", "-Xlint:none"), null, List.of(unit));
            try {
                for (CompilationUnitTree u : task.parse()) {
                    if (u.getPackageName() != null) result.packageName = u.getPackageName().toString();
                    for (Tree type : u.getTypeDecls()) {
                        if (type instanceof ClassTree) result.classNames.add(((ClassTree) type).getSimpleName().toString());
                    }
                }
                result.className = result.packageName.isEmpty() ? CLASS_NAME : result.packageName + "." + CLASS_NAME;
                task.generate();
            } catch (RuntimeException | Error e) {
                result.errors.add("the compiler failed: " + oneLine(e.toString()));
            }
        }
        int errorCount = 0;
        for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
            if (d.getKind() != Diagnostic.Kind.ERROR) continue;
            errorCount++;
            if (errorCount <= 10) {
                String where = d.getLineNumber() > 0 ? "line " + d.getLineNumber() + ": " : "";
                result.errors.add(where + oneLine(d.getMessage(Locale.ENGLISH)).replaceAll(" {2,}", " "));
            }
        }
        if (errorCount > 10) result.errors.add("... and " + (errorCount - 10) + " more errors");
        return result;
    }

    // ======================================================================
    //  Running the tests in a separate JVM (the marker's side)
    // ======================================================================

    static final String WORKER_FLAG = "--run-tests";   // internal: starts a test JVM
    static final String TAG = "@@marker@@ ";           // marks the test JVM's messages to the marker
    static final String EXIT = "System.exit";          // the "exception" recorded when the test JVM stops

    /** Makes sure that a test JVM can start, so that a set-up problem shows up once, not once per student. */
    static void checkWorkerJvm() {
        Path workDir = null;
        try {
            workDir = Files.createTempDirectory("marker-");
            JvmRun run = startWorker(workDir, List.of("--ping"), 60_000);
            if (run.lines.contains("READY")) return;
            System.err.println("Could not start a separate JVM to run the tests." + (run.errors.isEmpty() ? "" : " It said: " + run.errors));
        } catch (Exception e) {
            System.err.println("Could not start a separate JVM to run the tests: " + (e.getMessage() != null ? e.getMessage() : e));
        } finally {
            deleteQuietly(workDir);
        }
        System.err.println("Compile the marker with  javac Marker.java  and run it with  java Marker ...");
        System.exit(1);
    }

    /**
     * Runs every test case in a test JVM. If the test JVM stops part-way (System.exit) or a test case
     * runs out of time (an infinite loop), a new test JVM carries on with the test cases that are left.
     */
    static RunResult runTests(Path workDir, Path classDir, String className) throws Exception {
        RunResult result = new RunResult();
        List<Integer> todo = new ArrayList<>();
        for (TestCase t : TESTS) {
            result.outcomes.put(t.index, new TestOutcome());
            todo.add(t.index);
        }
        while (!todo.isEmpty()) {
            String testList = todo.stream().map(String::valueOf).collect(Collectors.joining(","));
            long timeLimit = 30_000 + todo.size() * (TIME_LIMIT_MS + 1_000);
            JvmRun run = startWorker(workDir, List.of(classDir.toString(), className, testList), timeLimit);

            boolean ready = false;
            Set<Integer> started = new HashSet<>();
            Map<Integer, String> lastCall = new HashMap<>();   // test case -> the call it was running most recently
            for (String line : run.lines) {
                String kind = firstWord(line);
                String rest = afterFirstWord(line);
                try {
                    if (kind.equals("READY")) {
                        ready = true;
                    } else if (kind.equals("SETUP")) {
                        result.setupProblem = rest;
                    } else if (kind.equals("START")) {
                        started.add(Integer.parseInt(rest));
                    } else if (kind.equals("RUNNING")) {
                        lastCall.put(Integer.parseInt(firstWord(rest)), afterFirstWord(rest));
                    } else if (kind.equals("DETAIL")) {
                        result.outcomes.get(Integer.parseInt(firstWord(rest))).add(afterFirstWord(rest));
                    } else if (kind.equals("END")) {
                        result.outcomes.get(Integer.parseInt(rest)).ended = true;
                    }
                } catch (RuntimeException e) {
                    // not one of our lines; ignore it
                }
            }
            if (result.setupProblem != null) return result;
            if (!ready) {
                throw new IllegalStateException("the test JVM did not start"
                        + (run.errors.isEmpty() ? "" : ": " + shorten(run.errors, 300)));
            }
            List<Integer> left = new ArrayList<>();
            Integer stopped = null;   // the test case that was running when the test JVM stopped
            for (int i : todo) {
                if (result.outcomes.get(i).ended) continue;
                if (stopped == null && started.contains(i)) {
                    stopped = i;
                } else {
                    left.add(i);
                }
            }
            if (stopped != null) {
                TestOutcome o = result.outcomes.get(stopped);
                String call = lastCall.containsKey(stopped) ? lastCall.get(stopped) + ": " : "";
                if (run.finished) {
                    o.crash(EXIT, call + "the test JVM stopped during this call (does the code call System.exit?)");
                } else {
                    o.timeOut(call + "did not finish within the time limit (an infinite loop?)");
                }
                o.ended = true;
            } else if (left.size() == todo.size()) {   // no progress at all: give up rather than loop forever
                throw new IllegalStateException("the test JVM stopped without finishing a test case"
                        + (run.errors.isEmpty() ? "" : ": " + shorten(run.errors, 300)));
            }
            todo = left;
        }
        return result;
    }

    /** Starts a test JVM with the given arguments and waits (at most timeLimitMs) for it to finish. */
    static JvmRun startWorker(Path workDir, List<String> args, long timeLimitMs) throws Exception {
        List<String> command = workerCommand();
        command.addAll(args);
        Path out = workDir.resolve("test-jvm-output.txt");
        Path err = workDir.resolve("test-jvm-errors.txt");
        Process process = new ProcessBuilder(command)
                .directory(workDir.toFile())       // files that the student's code writes land in the temporary folder
                .redirectOutput(out.toFile())
                .redirectError(err.toFile())
                .start();
        JvmRun run = new JvmRun();
        run.finished = process.waitFor(timeLimitMs, TimeUnit.MILLISECONDS);
        if (!run.finished) {
            process.destroyForcibly();
            process.waitFor();
        }
        for (String line : readLines(out)) {
            if (line.startsWith(TAG)) run.lines.add(line.substring(TAG.length()));
        }
        run.errors = readLines(err).stream()
                .filter(line -> !line.startsWith("Picked up "))   // JAVA_TOOL_OPTIONS notices
                .collect(Collectors.joining(" ")).trim();
        return run;
    }

    /** The command that starts a new JVM running this marker in test mode. */
    static List<String> workerCommand() throws Exception {
        String java = Paths.get(System.getProperty("java.home"), "bin", isWindows() ? "java.exe" : "java").toString();
        List<String> command = new ArrayList<>(List.of(java, "-Xmx256m"));
        CodeSource code = Marker.class.getProtectionDomain().getCodeSource();
        if (code == null || code.getLocation() == null) {   // e.g. "java Marker.java" on JDK 11
            throw new IllegalStateException("cannot tell where the marker's class files are");
        }
        Path self = Paths.get(code.getLocation().toURI());
        if (self.toString().endsWith(".java")) {
            command.add(self.toString());                // the marker was started as: java Marker.java
        } else {
            command.add("-cp");
            command.add(self.toString());                // the folder (or jar) that holds Marker.class
            command.add(Marker.class.getName());
        }
        command.add(WORKER_FLAG);
        return command;
    }

    // ======================================================================
    //  The test JVM
    // ======================================================================

    /** Each test case runs in its own thread with a large stack, so deep (but finite) recursion is fine. */
    static final long TEST_STACK_BYTES = 64L * 1024 * 1024;

    /** The test JVM: loads the student's class, runs the test cases and reports every result to the marker. */
    static void workerMain(String[] args) throws Exception {
        PrintStream toMarker = new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8");
        if (args.length == 2 && args[1].equals("--ping")) {
            toMarker.println(TAG + "READY");
            Runtime.getRuntime().halt(0);
        }
        Path classDir = Paths.get(args[1]);
        String className = args[2];
        List<Integer> tests = new ArrayList<>();
        for (String s : args[3].split(",")) tests.add(Integer.parseInt(s));

        // Hide anything the student's code prints, and give it an empty System.in.
        PrintStream nowhere = new PrintStream(OutputStream.nullOutputStream());
        System.setOut(nowhere);
        System.setErr(nowhere);
        System.setIn(new ByteArrayInputStream(new byte[0]));

        Emitter out = new Emitter(toMarker);
        Student loaded;
        try {
            loaded = new Student(classDir, className);
        } catch (SetupException e) {
            out.line("SETUP " + e.getMessage());
            Runtime.getRuntime().halt(0);
            return;
        } catch (Throwable e) {
            out.line("SETUP could not load the class " + className + " (" + e + ")");
            Runtime.getRuntime().halt(0);
            return;
        }
        Student student = loaded;
        out.line("READY");

        for (int i : tests) {
            TestCase t = TESTS.get(i);
            out.line("START " + i);
            Thread thread = new Thread(null, () -> runTestCase(student, t, out), "test-" + i, TEST_STACK_BYTES);
            thread.setDaemon(true);
            thread.start();
            thread.join(TIME_LIMIT_MS);
            if (thread.isAlive()) {
                String call = out.lastCall(i);
                out.detail(i, "TIMEOUT", (call == null ? "" : call + ": ") + "did not finish within "
                        + seconds(TIME_LIMIT_MS) + " (an infinite loop?)");
                out.line("END " + i);
                Runtime.getRuntime().halt(0);   // the marker starts a new test JVM for the test cases that are left
            }
            out.line("END " + i);
        }
        out.line("DONE");
        Runtime.getRuntime().halt(0);   // stop now, even if the student's code started threads of its own
    }

    /** Runs every check of one test case, reporting each one that goes wrong. */
    static void runTestCase(Student s, TestCase t, Emitter out) {
        String missing = s.missing.get(t.spec);
        if (missing != null) {
            out.detail(t.index, "MISSING", missing);
            return;
        }
        for (Check c : t.checks) {
            out.running(t.index, c.call);
            try {
                String problem = c.body.run(s);
                if (problem != null) out.detail(t.index, "FAIL", c.call + ": " + problem);
            } catch (StudentException e) {
                Throwable thrown = e.thrown instanceof ExceptionInInitializerError && e.thrown.getCause() != null
                        ? e.thrown.getCause() : e.thrown;
                String hint = thrown instanceof IllegalArgumentException
                        ? " (IllegalArgumentException is allowed only from insert, for a key that is already in the tree)" : "";
                out.detail(t.index, "CRASH", simpleName(thrown) + " " + c.call + ": "
                        + describe(thrown, s.classNames) + e.context + hint);
            } catch (VirtualMachineError e) {   // e.g. OutOfMemoryError just after the student's code ran
                out.detail(t.index, "CRASH", simpleName(e) + " " + c.call + ": threw " + simpleName(e));
            } catch (Throwable e) {
                out.detail(t.index, "ERROR", c.call + ": the marker could not run this check (" + e + ")");
            }
        }
    }

    /** One line about an exception from the student's code: its type, the line it came from, and its message. */
    static String describe(Throwable e, Set<String> studentClasses) {
        if (e instanceof ExceptionInInitializerError && e.getCause() != null) e = e.getCause();
        StringBuilder s = new StringBuilder("threw ").append(simpleName(e));
        for (StackTraceElement frame : e.getStackTrace()) {
            if (studentClasses.contains(frame.getClassName()) && frame.getLineNumber() > 0) {
                s.append(" at line ").append(frame.getLineNumber()).append(" (in ").append(frame.getMethodName()).append(")");
                break;
            }
        }
        if (e instanceof StackOverflowError) {
            s.append(": infinite recursion? Check that every call gets closer to a base case");
        } else {
            String message;
            try {
                message = e.getMessage();
            } catch (Throwable ignored) {
                message = null;
            }
            if (message != null) s.append(": ").append(shorten(oneLine(message), 200));
        }
        return s.toString();
    }

    static String simpleName(Throwable e) {
        String name = e.getClass().getSimpleName();
        return name.isEmpty() ? e.getClass().getName() : name;
    }

    // ======================================================================
    //  The student's class, seen through reflection
    // ======================================================================

    static final String RULE_1 = "(Rule 1 in the README: the provided code must not be changed.)";

    /** A student's tree is read back into the marker's own nodes; more nodes than this means something is wrong. */
    static final int MAX_NODES = 20_000;

    static final class Student {
        final Class<?> treeClass;
        final Class<?> nodeClass;
        final Field root;
        final Field key;
        final Field height;
        final Field left;
        final Field right;
        final Constructor<?> treeConstructor;
        final Constructor<?> nodeConstructor;
        final Map<Spec, Method> methods = new EnumMap<>(Spec.class);
        final Map<Spec, String> missing = new EnumMap<>(Spec.class);   // why a method cannot be called
        final Set<String> classNames;                                  // the student's classes (for stack traces)

        Student(Path classDir, String className) throws Exception {
            classNames = classNamesIn(classDir);
            // The parent is the platform class loader, so no other AVLTree.class on the disk can get in the way.
            URLClassLoader loader = new URLClassLoader(new URL[]{classDir.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
            treeClass = Class.forName(className, false, loader);
            root = field(treeClass, "root", null);
            nodeClass = root.getType();
            if (nodeClass.isPrimitive() || nodeClass.getName().startsWith("java.")) {
                throw new SetupException("the root field should be a Node, but it is a " + nodeClass.getSimpleName() + ". " + RULE_1);
            }
            key = field(nodeClass, "key", int.class);
            height = field(nodeClass, "height", int.class);
            left = field(nodeClass, "left", nodeClass);
            right = field(nodeClass, "right", nodeClass);
            try {
                treeConstructor = treeClass.getDeclaredConstructor();
            } catch (NoSuchMethodException e) {
                throw new SetupException("AVLTree has no constructor without parameters. " + RULE_1);
            }
            treeConstructor.setAccessible(true);
            nodeConstructor = pickNodeConstructor(nodeClass);
            for (Spec spec : Spec.values()) {
                Class<?>[] params = new Class<?>[spec.params.length];
                for (int i = 0; i < params.length; i++) {
                    params[i] = spec.params[i] == NodeParameter.class ? nodeClass : spec.params[i];
                }
                try {
                    Method m = treeClass.getDeclaredMethod(spec.javaName, params);
                    m.setAccessible(true);
                    methods.put(spec, m);
                } catch (NoSuchMethodException | LinkageError e) {
                    missing.put(spec, "method not found; it should be: " + spec.header + similarMethods(treeClass, spec.javaName));
                }
            }
        }

        static Field field(Class<?> cls, String name, Class<?> type) throws SetupException {
            try {
                Field f = cls.getDeclaredField(name);
                if (type != null && f.getType() != type) {
                    throw new SetupException("the field " + name + " in " + cls.getSimpleName() + " has the wrong type. " + RULE_1);
                }
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                throw new SetupException("there is no field named " + name + " in " + cls.getSimpleName() + ". " + RULE_1);
            }
        }

        /** Prefers Node(int key), as in the provided code; any other constructor works too (the fields are set anyway). */
        Constructor<?> pickNodeConstructor(Class<?> nodeClass) throws SetupException {
            Constructor<?> best = null;
            int bestRank = -1;
            for (Constructor<?> c : nodeClass.getDeclaredConstructors()) {
                List<Class<?>> p = Arrays.asList(c.getParameterTypes());
                int rank = p.equals(List.of(int.class)) || p.equals(List.of(treeClass, int.class)) ? 2
                        : p.contains(int.class) ? 1 : 0;
                if (rank > bestRank) {
                    best = c;
                    bestRank = rank;
                }
            }
            if (best == null) throw new SetupException("the Node class has no constructor. " + RULE_1);
            best.setAccessible(true);
            return best;
        }

        /** Builds the student's version of a tree, node by node, with the stored heights of r. */
        Object newTree(RefNode r) throws StudentException {
            Object tree = construct(treeConstructor);
            set(root, tree, newNode(r, tree));
            return tree;
        }

        Object newNode(RefNode r, Object tree) throws StudentException {
            if (r == null) return null;
            Class<?>[] types = nodeConstructor.getParameterTypes();
            Object[] args = new Object[types.length];
            for (int i = 0; i < types.length; i++) {
                if (types[i] == int.class || types[i] == Integer.class) args[i] = r.key;
                else if (types[i] == treeClass) args[i] = tree;   // Node is an inner (non-static) class
                else args[i] = defaultValue(types[i]);
            }
            Object node = construct(nodeConstructor, args);
            setInt(key, node, r.key);
            setInt(height, node, r.height);
            set(left, node, newNode(r.left, tree));
            set(right, node, newNode(r.right, tree));
            return node;
        }

        Object root(Object tree) {
            return get(root, tree);
        }

        /** The node with this key, found by walking down from the root. (The marker built the tree, so it is a BST.) */
        Object find(Object tree, int k) {
            Object n = get(root, tree);
            while (n != null && getInt(key, n) != k) n = get(k < getInt(key, n) ? left : right, n);
            return n;
        }

        /** Every node of a tree the marker has just built, children before their parent. */
        List<Object> postOrder(Object tree) {
            List<Object> result = new ArrayList<>();
            addPostOrder(get(root, tree), result);
            return result;
        }

        private void addPostOrder(Object n, List<Object> result) {
            if (n == null) return;
            addPostOrder(get(left, n), result);
            addPostOrder(get(right, n), result);
            result.add(n);
        }

        /** Reads the subtree whose top node is node, without trusting it to be a proper tree. */
        RefNode read(Object node) throws NotATree {
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            return readNode(node, seen);
        }

        private RefNode readNode(Object node, Set<Object> seen) throws NotATree {
            if (node == null) return null;
            if (!seen.add(node)) {
                throw new NotATree("two links lead to the node with key " + getInt(key, node)
                        + " (a cycle, or one node in two places)");
            }
            if (seen.size() > MAX_NODES) throw new NotATree("it has more than " + MAX_NODES + " nodes");
            RefNode copy = new RefNode(getInt(key, node));
            copy.height = getInt(height, node);
            copy.left = readNode(get(left, node), seen);
            copy.right = readNode(get(right, node), seen);
            return copy;
        }

        /**
         * null if the subtree whose top node is node matches expected: the same keys and links and,
         * if heights is true, the same stored heights. Otherwise "expected ..., got ...".
         */
        String compare(Object node, RefNode expected, boolean heights) {
            RefNode actual;
            try {
                actual = read(node);
            } catch (NotATree e) {
                return "afterwards it is not a proper tree: " + e.getMessage();
            }
            return Ref.difference(expected, actual, heights);
        }

        /** null if the tree still matches the original (links and stored heights); otherwise what it looks like now. */
        String changedTree(Object tree, RefNode original) {
            try {
                RefNode now = read(get(root, tree));
                return Ref.sameTree(original, now) ? null : Ref.format(now, true);
            } catch (NotATree e) {
                return "something that is not a tree (" + e.getMessage() + ")";
            }
        }

        Object call(Spec spec, Object tree, Object... args) throws StudentException {
            try {
                return methods.get(spec).invoke(tree, args);
            } catch (InvocationTargetException e) {
                throw new StudentException(e.getCause() != null ? e.getCause() : e, "");
            } catch (LinkageError | StackOverflowError e) {   // e.g. the class's static initializer failed
                throw new StudentException(e, "");
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        static Object construct(Constructor<?> c, Object... args) throws StudentException {
            try {
                return c.newInstance(args);
            } catch (InvocationTargetException e) {
                throw new StudentException(e.getCause() != null ? e.getCause() : e,
                        " (while the marker was building the test tree)");
            } catch (LinkageError e) {
                throw new StudentException(e, " (while the marker was building the test tree)");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        static void set(Field f, Object target, Object v) {
            try {
                f.set(target, v);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        static void setInt(Field f, Object target, int v) {
            try {
                f.setInt(target, v);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        static Object get(Field f, Object target) {
            try {
                return f.get(target);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        static int getInt(Field f, Object target) {
            try {
                return f.getInt(target);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        static Object defaultValue(Class<?> type) {
            if (!type.isPrimitive()) return null;
            if (type == boolean.class) return false;
            if (type == char.class) return '\0';
            if (type == byte.class) return (byte) 0;
            if (type == short.class) return (short) 0;
            if (type == long.class) return 0L;
            if (type == float.class) return 0f;
            if (type == double.class) return 0d;
            return 0;
        }

        /** The names of the classes in classDir, e.g. AVLTree and AVLTree$Node. */
        static Set<String> classNamesIn(Path classDir) throws IOException {
            try (Stream<Path> walk = Files.walk(classDir)) {
                return walk.filter(p -> p.toString().endsWith(".class"))
                        .map(p -> slashes(classDir.relativize(p)).replace('/', '.').replaceAll("\\.class$", ""))
                        .collect(Collectors.toSet());
            }
        }

        /** " (found: Node RotateRight(Node))" if the class has methods with a similar name. */
        static String similarMethods(Class<?> cls, String name) {
            List<String> similar = new ArrayList<>();
            try {
                for (Method m : cls.getDeclaredMethods()) {
                    if (m.getName().equalsIgnoreCase(name)) {
                        similar.add(m.getReturnType().getSimpleName() + " " + m.getName() + "(" + Arrays.stream(m.getParameterTypes())
                                .map(Class::getSimpleName).collect(Collectors.joining(", ")) + ")");
                    }
                }
            } catch (LinkageError e) {
                // cannot list the methods; say nothing more
            }
            return similar.isEmpty() ? "" : " (found: " + String.join(", ", similar) + ")";
        }
    }

    /** What the test JVM tells the marker. Every message is one line that starts with TAG. */
    static final class Emitter {
        final PrintStream out;
        final Map<Integer, String> calls = new ConcurrentHashMap<>();

        Emitter(PrintStream out) {
            this.out = out;
        }

        void line(String text) {
            out.println(TAG + oneLine(text));
        }

        void running(int test, String call) {
            calls.put(test, call);
            line("RUNNING " + test + " " + call);
        }

        void detail(int test, String kind, String text) {
            line("DETAIL " + test + " " + kind + " " + text);
        }

        String lastCall(int test) {
            return calls.get(test);
        }
    }

    // ======================================================================
    //  The reference AVL tree: trusted versions of the seven methods, and
    //  level-order notation with heights
    // ======================================================================

    static final class RefNode {
        final int key;
        int height;
        RefNode left;
        RefNode right;

        RefNode(int key) {
            this.key = key;
        }
    }

    static final class Ref {

        /** In parse(): a node whose height is not written, so it gets the one its children give it. */
        static final int UNKNOWN = Integer.MIN_VALUE;

        static int height(RefNode n) {
            return n == null ? -1 : n.height;
        }

        static void updateHeight(RefNode n) {
            n.height = 1 + Math.max(height(n.left), height(n.right));
        }

        static int balance(RefNode n) {
            return n == null ? 0 : height(n.left) - height(n.right);
        }

        static RefNode rotateRight(RefNode node) {
            RefNode child = node.left;
            node.left = child.right;
            child.right = node;
            updateHeight(node);
            updateHeight(child);
            return child;
        }

        static RefNode rotateLeft(RefNode node) {
            RefNode child = node.right;
            node.right = child.left;
            child.left = node;
            updateHeight(node);
            updateHeight(child);
            return child;
        }

        static RefNode rebalance(RefNode node) {
            updateHeight(node);
            int b = balance(node);
            if (b > 1) {
                if (balance(node.left) < 0) node.left = rotateLeft(node.left);
                return rotateRight(node);
            }
            if (b < -1) {
                if (balance(node.right) > 0) node.right = rotateRight(node.right);
                return rotateLeft(node);
            }
            return node;
        }

        static RefNode insert(RefNode node, int key) {
            if (node == null) return new RefNode(key);
            if (key < node.key) node.left = insert(node.left, key);
            else if (key > node.key) node.right = insert(node.right, key);
            else throw new IllegalArgumentException("key " + key + " is already in the tree");
            return rebalance(node);
        }

        static RefNode insertAll(int... keys) {
            RefNode root = null;
            for (int key : keys) root = insert(root, key);
            return root;
        }

        static RefNode find(RefNode n, int key) {
            while (n != null && n.key != key) n = key < n.key ? n.left : n.right;
            return n;
        }

        static int size(RefNode n) {
            return n == null ? 0 : 1 + size(n.left) + size(n.right);
        }

        static int realHeight(RefNode n) {
            return n == null ? -1 : 1 + Math.max(realHeight(n.left), realHeight(n.right));
        }

        static List<Integer> inorder(RefNode n) {
            List<Integer> result = new ArrayList<>();
            inorder(n, result);
            return result;
        }

        static void inorder(RefNode n, List<Integer> result) {
            if (n == null) return;
            inorder(n.left, result);
            result.add(n.key);
            inorder(n.right, result);
        }

        static RefNode copy(RefNode n) {
            if (n == null) return null;
            RefNode c = new RefNode(n.key);
            c.height = n.height;
            c.left = copy(n.left);
            c.right = copy(n.right);
            return c;
        }

        /** The same keys and links. */
        static boolean sameLinks(RefNode a, RefNode b) {
            if (a == null || b == null) return a == b;
            return a.key == b.key && sameLinks(a.left, b.left) && sameLinks(a.right, b.right);
        }

        /** The same keys, links and stored heights. */
        static boolean sameTree(RefNode a, RefNode b) {
            if (a == null || b == null) return a == b;
            return a.key == b.key && a.height == b.height && sameTree(a.left, b.left) && sameTree(a.right, b.right);
        }

        /** null if actual matches expected (with heights, if heights is true); otherwise "expected ..., got ...". */
        static String difference(RefNode expected, RefNode actual, boolean heights) {
            if (heights ? sameTree(expected, actual) : sameLinks(expected, actual)) return null;
            if (size(expected) <= 31 && size(actual) <= 31) {
                return "expected " + format(expected, heights) + ", got " + format(actual, heights);
            }
            return "expected a tree with " + size(expected) + " nodes and height " + realHeight(expected)
                    + ", got one with " + size(actual) + " nodes and height " + realHeight(actual)
                    + "; the first difference is " + firstDifference(expected, actual, heights, "root");
        }

        /** Where two trees first differ, in pre-order, e.g. "at root.left.right: expected 24:3, got 23:2". */
        static String firstDifference(RefNode e, RefNode a, boolean heights, String where) {
            if (e == null && a == null) return null;
            if (e == null || a == null || e.key != a.key || (heights && e.height != a.height)) {
                return "at " + where + ": expected " + describeNode(e, heights) + ", got " + describeNode(a, heights);
            }
            String d = firstDifference(e.left, a.left, heights, where + ".left");
            return d != null ? d : firstDifference(e.right, a.right, heights, where + ".right");
        }

        static String describeNode(RefNode n, boolean heights) {
            if (n == null) return "no node";
            return heights ? n.key + ":" + n.height : String.valueOf(n.key);
        }

        /** null if the in-order lists are the same; otherwise what is wrong. */
        static String keysProblem(List<Integer> expected, List<Integer> actual) {
            if (expected.equals(actual)) return null;
            if (expected.size() != actual.size()) {
                return "the tree holds " + actual.size() + " keys instead of " + expected.size();
            }
            for (int i = 0; ; i++) {
                if (!expected.get(i).equals(actual.get(i))) {
                    return "the keys are not in binary-search-tree order: an in-order walk finds " + actual.get(i)
                            + " where " + expected.get(i) + " should be";
                }
            }
        }

        /** null if every stored height is right and every node is balanced; otherwise the first problem, bottom-up. */
        static String avlProblem(RefNode n) {
            if (n == null) return null;
            String p = avlProblem(n.left);
            if (p == null) p = avlProblem(n.right);
            if (p != null) return p;
            int real = 1 + Math.max(height(n.left), height(n.right));   // the children's heights are already checked
            if (n.height != real) {
                return "not a valid AVL tree: node " + n.key + " stores height " + n.height + ", but its subtree has height " + real;
            }
            int b = balance(n);
            if (b < -1 || b > 1) {
                return "not a valid AVL tree: node " + n.key + " is not balanced (balance factor " + (b > 0 ? "+" : "") + b + ")";
            }
            return null;
        }

        /** The nodes in level order. */
        static List<RefNode> nodes(RefNode root) {
            List<RefNode> result = new ArrayList<>();
            if (root == null) return result;
            ArrayDeque<RefNode> queue = new ArrayDeque<>();
            queue.add(root);
            while (!queue.isEmpty()) {
                RefNode n = queue.remove();
                result.add(n);
                if (n.left != null) queue.add(n.left);
                if (n.right != null) queue.add(n.right);
            }
            return result;
        }

        /**
         * Builds a tree from level-order notation, e.g. "[30, 20, null, 10]". A key may carry its stored
         * height, as in "[40, 20:3, 60:5]"; any other node gets 1 + the larger of its children's heights.
         */
        static RefNode parse(String levelOrder) {
            String s = levelOrder.trim();
            if (!s.startsWith("[") || !s.endsWith("]")) throw new IllegalArgumentException("not a level-order list: " + levelOrder);
            s = s.substring(1, s.length() - 1).trim();
            if (s.isEmpty()) return null;
            String[] parts = s.split(",");
            RefNode[] nodes = new RefNode[parts.length];
            for (int i = 0; i < parts.length; i++) {
                String p = parts[i].trim();
                if (p.equals("null")) continue;
                String[] keyAndHeight = p.split(":");
                nodes[i] = new RefNode(Integer.parseInt(keyAndHeight[0].trim()));
                nodes[i].height = keyAndHeight.length > 1 ? Integer.parseInt(keyAndHeight[1].trim()) : UNKNOWN;
            }
            if (nodes[0] == null) return null;
            ArrayDeque<RefNode> waiting = new ArrayDeque<>();
            waiting.add(nodes[0]);
            int i = 1;
            while (i < nodes.length) {
                RefNode parent = waiting.remove();
                parent.left = nodes[i];
                if (nodes[i] != null) waiting.add(nodes[i]);
                i++;
                if (i < nodes.length) {
                    parent.right = nodes[i];
                    if (nodes[i] != null) waiting.add(nodes[i]);
                }
                i++;
            }
            fillHeights(nodes[0]);
            return nodes[0];
        }

        static void fillHeights(RefNode n) {
            if (n == null) return;
            fillHeights(n.left);
            fillHeights(n.right);
            if (n.height == UNKNOWN) updateHeight(n);
        }

        /** The tree in level-order notation, exactly as AVLTree.toString writes it (heights) or with keys only. */
        static String format(RefNode root, boolean heights) {
            List<String> items = new ArrayList<>();
            List<RefNode> level = new ArrayList<>();
            level.add(root);
            while (!level.isEmpty()) {
                List<RefNode> next = new ArrayList<>();
                for (RefNode n : level) {
                    if (n == null) {
                        items.add("null");
                    } else {
                        items.add(heights ? n.key + ":" + n.height : String.valueOf(n.key));
                        next.add(n.left);
                        next.add(n.right);
                    }
                }
                level = next;
            }
            while (!items.isEmpty() && items.get(items.size() - 1).equals("null")) items.remove(items.size() - 1);
            return "[" + String.join(", ", items) + "]";
        }

        /** n different random keys from lo to hi, in random order. The seed fixes them. */
        static int[] randomKeys(int n, int lo, int hi, long seed) {
            Random random = new Random(seed);
            Set<Integer> keys = new LinkedHashSet<>();
            while (keys.size() < n) keys.add(lo + random.nextInt(hi - lo + 1));
            return keys.stream().mapToInt(Integer::intValue).toArray();
        }
    }

    // ======================================================================
    //  Small helpers
    // ======================================================================

    /** A value as the report shows it. */
    static String show(Object value) {
        if (value == null) return "null";
        String s;
        try {
            s = String.valueOf(value);
        } catch (Throwable e) {
            s = "a " + value.getClass().getSimpleName();
        }
        return shorten(oneLine(s), 300);
    }

    static List<String> readLines(Path file) {
        try {
            return Arrays.asList(new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\\R"));
        } catch (IOException e) {
            return List.of();
        }
    }

    static void deleteQuietly(Path dir) {
        if (dir == null) return;
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) {
                Files.deleteIfExists(p);
            }
        } catch (IOException | RuntimeException e) {
            // a leftover temporary folder does no harm
        }
    }

    static String oneLine(String s) {
        return s.replaceAll("\\s*\\R\\s*", "; ").trim();
    }

    static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "... (" + s.length() + " characters)";
    }

    static String padRight(String s, int width) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < width) b.append(' ');
        return b.toString();
    }

    static String seconds(long ms) {
        return (ms % 1000 == 0 ? String.valueOf(ms / 1000) : String.valueOf(ms / 1000.0)) + " seconds";
    }

    static String slashes(Path p) {
        return p.toString().replace('\\', '/');
    }

    static String firstWord(String s) {
        int space = s.indexOf(' ');
        return space < 0 ? s : s.substring(0, space);
    }

    static String afterFirstWord(String s) {
        int space = s.indexOf(' ');
        return space < 0 ? "" : s.substring(space + 1);
    }

    static String safeFileName(String id) {
        return id.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static String csvField(String s) {
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    // ======================================================================
    //  Building blocks
    // ======================================================================

    /** Runs one check on the student's code. */
    interface Body {
        /** Returns null if the result is right, or what went wrong. Throws StudentException if the student's code threw. */
        String run(Student s) throws StudentException;
    }

    /** One check: what the report calls it (e.g. "rotateRight(30) on [30, 20, null, 10]"), and how to run it. */
    static final class Check {
        final String call;
        final Body body;

        Check(String call, Body body) {
            this.call = call;
            this.body = body;
        }
    }

    /** One test case: earns its marks only if every check in it is right. */
    static final class TestCase {
        final int index;            // position in TESTS
        final Spec spec;
        final int number;           // 1 to 5 within its method
        final String description;
        final List<Check> checks;
        final int marks;

        TestCase(int index, Spec spec, int number, String description, List<Check> checks) {
            this.index = index;
            this.spec = spec;
            this.number = number;
            this.description = description;
            this.checks = checks;
            this.marks = spec.marksPerTest;
        }
    }

    /** What happened in one test case, as the marker heard it from the test JVM. */
    static final class TestOutcome {
        final List<String> problems = new ArrayList<>();   // wrong answers, time-outs, a missing method
        final List<String> crashes = new ArrayList<>();    // unexpected exceptions
        String crashName;                                  // the first unexpected exception, e.g. "NullPointerException"
        boolean ended;
        boolean timedOut;
        boolean missing;
        boolean markerError;

        /** kindAndText is "FAIL text", "CRASH ExceptionName text", "TIMEOUT text", "MISSING text" or "ERROR text". */
        void add(String kindAndText) {
            String kind = firstWord(kindAndText);
            String text = afterFirstWord(kindAndText);
            switch (kind) {
                case "CRASH":
                    crash(firstWord(text), afterFirstWord(text));
                    break;
                case "TIMEOUT":
                    timeOut(text);
                    break;
                case "MISSING":
                    missing = true;
                    problems.add(text);
                    break;
                case "ERROR":
                    markerError = true;
                    problems.add("MARKER ERROR: " + text);
                    break;
                default:
                    problems.add(text);
            }
        }

        void crash(String exceptionName, String text) {
            if (crashName == null) crashName = exceptionName;
            crashes.add(text);
        }

        void timeOut(String text) {
            timedOut = true;
            problems.add(text);
        }

        boolean passed() {
            return ended && problems.isEmpty() && crashes.isEmpty();
        }

        String status() {
            if (!crashes.isEmpty()) return "CRASH";
            if (markerError) return "ERROR";
            if (timedOut) return "TIMEOUT";
            if (missing) return "MISSING";
            return passed() ? "PASS" : "FAIL";
        }

        List<String> details() {
            List<String> all = new ArrayList<>(crashes);
            all.addAll(problems);
            return all;
        }
    }

    static final class RunResult {
        final Map<Integer, TestOutcome> outcomes = new HashMap<>();
        String setupProblem;   // set if the student's class cannot be tested at all
    }

    /** What a test JVM printed for the marker. */
    static final class JvmRun {
        final List<String> lines = new ArrayList<>();
        boolean finished;      // false if it was stopped for taking too long
        String errors = "";    // what it printed on stderr
    }

    /** The file chosen for marking. */
    static final class Found {
        final String where;    // how the report names it
        final byte[] bytes;
        final List<String> notes = new ArrayList<>();

        Found(String where, byte[] bytes) {
            this.where = where;
            this.bytes = bytes;
        }
    }

    static final class Compiled {
        final List<String> errors = new ArrayList<>();
        final List<String> classNames = new ArrayList<>();   // the top-level classes in the file
        String packageName = "";
        String className = CLASS_NAME;                       // with the package, if there is one
    }

    /** The marks and the report for one submission. */
    static final class Result {
        final String id;
        final List<String> report = new ArrayList<>();
        final Map<Spec, Integer> marks = new EnumMap<>(Spec.class);
        final Set<String> notes = new LinkedHashSet<>();     // short notes for grades.csv

        Result(String id) {
            this.id = id;
        }

        int total() {
            int sum = 0;
            for (int m : marks.values()) sum += m;
            return sum;
        }
    }

    /** A problem with the submission that makes it score 0 (no AVLTree.java, not a zip, ...). */
    static final class Problem extends Exception {
        final String note;

        Problem(String message, String note) {
            super(message);
            this.note = note;
        }
    }

    /** The student's code threw something: always an unexpected exception, unless the check says otherwise. */
    static final class StudentException extends Exception {
        final Throwable thrown;
        final String context;

        StudentException(Throwable thrown, String context) {
            super(thrown);
            this.thrown = thrown;
            this.context = context;
        }
    }

    /** The student's class cannot be tested at all (for example, the Node class was changed). */
    static final class SetupException extends Exception {
        SetupException(String message) {
            super(message);
        }
    }

    /** The student's "tree" has a cycle, or is far too big. */
    static final class NotATree extends Exception {
        NotATree(String message) {
            super(message);
        }
    }
}
