package com.entropymod.harness;

import com.entropymod.entropy.EffectCategory;
import com.entropymod.entropy.EffectDefinition;
import com.entropymod.entropy.EffectPhase;
import com.entropymod.entropy.EffectRegistry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.entropymod.harness.Checks.check;
import static com.entropymod.harness.Checks.section;

/**
 * Writes {@code docs/EFFECTS.md} from {@link EffectRegistry} ({@code ./gradlew effectsDoc}), and
 * fails the harness when the committed file no longer matches.
 *
 * <p>Every column but the last is derived: the registry supplies the effect, git
 * history supplies the commit. The last column, "In-game tested", is the one thing
 * in the file a person writes, so its cells are read back and kept on regeneration,
 * and the staleness check ignores them.
 */
public final class EffectsDoc {

	private static final Path OUT = Path.of("docs", "EFFECTS.md");
	private static final String REGISTRY = "src/main/java/com/entropymod/entropy/EffectRegistry.java";
	private static final Pattern ADDED = Pattern.compile("^\\+\\s*register\\(\"([a-z0-9_]+)\"");
	/** The id and the seven other generated columns, then whatever was typed in the last one, stray pipes included. */
	private static final Pattern ROW = Pattern.compile(
			"^(\\| `([a-z0-9_]+)` \\|(?:(?:[^|\\\\]|\\\\.)*\\|){7})(.*?)\\|?\\s*$");
	private static final String UNCOMMITTED = "uncommitted";
	private static final int[][] BANDS = {{0, 25}, {26, 50}, {51, 75}, {76, 100}};

	public static void main(String[] args) throws Exception {
		Map<String, String> tested = Files.exists(OUT) ? testedCells(Files.readString(OUT)) : Map.of();
		String doc = render(introducedBy(), tested);
		Files.createDirectories(OUT.getParent());
		Files.writeString(OUT, doc);
		System.out.println("Wrote " + OUT + ": " + EffectRegistry.all().size() + " effects, "
				+ testedCells(doc).values().stream().filter("untested"::equals).count() + " marked untested");
	}

	// ------------------------------------------------------------------
	// The staleness check, run by HarnessMain
	// ------------------------------------------------------------------

	static void checks() {
		section("docs/EFFECTS.md matches EffectRegistry");
		try {
			String file = Files.readString(OUT);
			Map<String, String> introduced = introducedBy();
			List<String> problems = drift(file, introduced);
			problems.forEach(problem -> System.out.println("        " + problem));
			check(problems.isEmpty(), "docs/EFFECTS.md is current (" + problems.size()
					+ " differing lines) -- if this fails, run ./gradlew effectsDoc and commit the result");

			// The check itself: it must ignore the tested column and nothing else.
			Matcher firstRow = file.lines().map(ROW::matcher).filter(Matcher::matches).findFirst().orElseThrow();
			String line = firstRow.group();
			check(drift(file.replace(line, firstRow.group(1) + " worked | felt weak |"), introduced).equals(problems),
					"...typing in the tested column is not drift, even with a stray pipe");
			check(!drift(file.replace(line, line.replace("0-25", "0-26")), introduced).equals(problems),
					"...a changed generated column is");
			check(!drift(file.replace(line, ""), introduced).equals(problems),
					"...and so is a missing row");
		} catch (Exception e) {
			check(false, "docs/EFFECTS.md could not be checked: " + e);
		}
	}

	/**
	 * Compares every generated line of {@code file} with a fresh render, ignoring the tested column.
	 * Empty means the file is current.
	 *
	 * <p>A row that says "uncommitted" is accepted: an effect and its row belong in one commit, and that
	 * commit's hash cannot be known while writing it. The next regeneration fills it in.
	 */
	private static List<String> drift(String file, Map<String, String> introduced) {
		Map<String, String> commits = new LinkedHashMap<>(introduced);
		List<String> actual = file.lines().map(EffectsDoc::withoutTested).toList();
		for (String line : actual) {
			Matcher row = ROW.matcher(line);
			if (row.matches() && line.endsWith("| " + UNCOMMITTED + " |")) {
				commits.remove(row.group(2));
			}
		}
		List<String> expected = render(commits, Map.of()).lines().map(EffectsDoc::withoutTested).toList();

		List<String> problems = new ArrayList<>();
		expected.stream().filter(line -> !actual.contains(line)).forEach(line -> problems.add("missing: " + line));
		actual.stream().filter(line -> !expected.contains(line)).forEach(line -> problems.add("stale:   " + line));
		if (problems.isEmpty() && !actual.equals(expected)) {
			problems.add("same lines, but reordered or repeated");
		}
		return problems;
	}

	private static String withoutTested(String line) {
		Matcher row = ROW.matcher(line);
		return row.matches() ? row.group(1) : line;
	}

	// ------------------------------------------------------------------
	// Rendering
	// ------------------------------------------------------------------

	private static String render(Map<String, String> introduced, Map<String, String> tested) {
		List<EffectDefinition> effects = EffectRegistry.all();

		// The newest batch is whatever is not committed yet, else the last commit that added an id.
		String newest = null;
		for (Map.Entry<String, String> entry : introduced.entrySet()) {
			if (EffectRegistry.byId(entry.getKey()) != null) {
				newest = entry.getValue();
			}
		}
		if (!effects.stream().allMatch(e -> introduced.containsKey(e.id()))) {
			newest = UNCOMMITTED;
		}

		StringBuilder rows = new StringBuilder();
		for (EffectDefinition e : effects) {
			String commit = introduced.getOrDefault(e.id(), UNCOMMITTED);
			String cell = tested.getOrDefault(e.id(), commit.equals(newest) ? "untested" : "");
			rows.append("| `").append(e.id())
					.append("` | ").append(cell(e.displayName()))
					.append(" | ").append(e.phase())
					.append(" | ").append(e.minEntropy()).append('-').append(e.maxEntropy())
					.append(" | ").append(e.category())
					.append(" | ").append(e.counterplay() ? "yes" : "no")
					.append(" | ").append(cell(e.description()))
					.append(" | ").append(commit.equals(UNCOMMITTED) ? commit : "`" + commit + "`")
					.append(" |").append(cell.isEmpty() ? " " : " " + cell + " ").append("|\n");
		}

		return """
				<!-- GENERATED FILE. Regenerate with: ./gradlew effectsDoc   (Windows: .\\gradlew effectsDoc) -->

				# Effects

				""" + coverage(effects) + """

				## Every effect

				**Regenerate with `./gradlew effectsDoc`** (Windows: `.\\gradlew effectsDoc`). Generated from
				`EffectRegistry` by `EffectsDoc` in `src/harness`. Don't edit this file by hand, except the last
				column: the harness fails if anything else differs from the registry.

				**In-game tested** is the playtest checklist, and it is yours to fill in: regenerating keeps what is
				there. `untested` marks the newest batch in the registry's git history. An empty cell means nothing
				has been recorded, not that the effect was tested.

				**Introduced in** is the first commit where the effect's id appears in `EffectRegistry.java`, so a
				renamed id points at its rename.

				| Id | Name | Phase | Entropy | Category | Counterplay | Description | Introduced in | In-game tested |
				|---|---|---|---|---|---|---|---|---|
				""" + rows;
	}

	/** Effect counts by phase and band, and by category, padded so the tables also read as plain text. */
	private static String coverage(List<EffectDefinition> effects) {
		StringBuilder out = new StringBuilder("## Coverage\n\n" + effects.size() + " effects. ").append("""
				An effect whose entropy range spans bands counts in every band it overlaps, so the
				bands add up to more than "All". One that starts at exactly 25 counts in 0-25.

				""");

		List<String> header = new ArrayList<>(List.of("Phase"));
		for (int[] band : BANDS) {
			header.add(band[0] + "-" + band[1]);
		}
		header.add("All");
		out.append(row(header)).append(rule(header.size()));
		for (EffectPhase phase : EffectPhase.values()) {
			List<String> cells = new ArrayList<>(List.of(phase.name()));
			for (int[] band : BANDS) {
				cells.add(count(effects, e -> e.phase() == phase
						&& e.minEntropy() <= band[1] && e.maxEntropy() >= band[0]));
			}
			cells.add(count(effects, e -> e.phase() == phase));
			out.append(row(cells));
		}

		out.append('\n').append(row(List.of("Category", "GOOD", "BAD", "All"))).append(rule(4));
		for (EffectCategory category : EffectCategory.values()) {
			out.append(row(List.of(category.name(),
					count(effects, e -> e.category() == category && e.phase() == EffectPhase.GOOD),
					count(effects, e -> e.category() == category && e.phase() == EffectPhase.BAD),
					count(effects, e -> e.category() == category))));
		}
		return out.toString();
	}

	private static String count(List<EffectDefinition> effects, Predicate<EffectDefinition> which) {
		return String.valueOf(effects.stream().filter(which).count());
	}

	private static String row(List<String> cells) {
		StringBuilder out = new StringBuilder("| %-9s |".formatted(cells.get(0)));
		cells.stream().skip(1).forEach(cell -> out.append(" %6s |".formatted(cell)));
		return out.append('\n').toString();
	}

	private static String rule(int columns) {
		return "|-----------|" + "-------:|".repeat(columns - 1) + "\n";
	}

	/** A pipe would end the table cell early. */
	private static String cell(String text) {
		return text.replace("|", "\\|");
	}

	// ------------------------------------------------------------------
	// Inputs
	// ------------------------------------------------------------------

	/** Effect id to the first commit that added a {@code register("id"} line for it, oldest first. */
	private static Map<String, String> introducedBy() throws IOException, InterruptedException {
		// A shallow clone would credit every effect to its one commit, so refuse instead of lying.
		if (git("rev-parse", "--is-shallow-repository").strip().equals("true")) {
			throw new IllegalStateException("Shallow clone: run `git fetch --unshallow` first");
		}
		Map<String, String> introduced = new LinkedHashMap<>();
		String commit = null;
		for (String line : git("log", "--reverse", "--topo-order", "-p", "--no-color",
				"--format=commit %H", "--", REGISTRY).lines().toList()) {
			if (line.startsWith("commit ")) {
				// A fixed 7, not %h: git lengthens %h by repository size, so it can differ between clones.
				commit = line.substring("commit ".length()).substring(0, 7);
			}
			Matcher added = ADDED.matcher(line);
			if (added.find()) {
				introduced.putIfAbsent(added.group(1), commit);
			}
		}
		return introduced;
	}

	private static String git(String... args) throws IOException, InterruptedException {
		List<String> command = new ArrayList<>(List.of("git"));
		command.addAll(List.of(args));
		Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
		String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		if (process.waitFor() != 0) {
			throw new IllegalStateException("git failed: " + command);
		}
		return out;
	}

	/** The hand-written last column of an existing file, by effect id. */
	private static Map<String, String> testedCells(String file) {
		Map<String, String> cells = new HashMap<>();
		file.lines().map(ROW::matcher).filter(Matcher::matches)
				.forEach(row -> cells.put(row.group(2), row.group(3).strip()));
		return cells;
	}

	private EffectsDoc() {}
}
