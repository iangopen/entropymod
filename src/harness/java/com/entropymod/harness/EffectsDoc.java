package com.entropymod.harness;

import com.entropymod.entropy.EffectDefinition;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes {@code docs/EFFECTS.md} from {@link EffectRegistry}. Run with
 * {@code ./gradlew effectsDoc}.
 *
 * <p>Every column but the last is derived: the registry supplies the effect, git
 * history supplies the commit. The last column, "In-game tested", is the one thing
 * in the file a person writes, so its cells are read back and kept on regeneration.
 */
public final class EffectsDoc {

	private static final Path OUT = Path.of("docs", "EFFECTS.md");
	private static final String REGISTRY = "src/main/java/com/entropymod/entropy/EffectRegistry.java";
	private static final Pattern ADDED = Pattern.compile("^\\+\\s*register\\(\"([a-z0-9_]+)\"");
	private static final Pattern ROW = Pattern.compile("^\\| `([a-z0-9_]+)` \\|.*(?<!\\\\)\\|((?:[^|]|(?<=\\\\)\\|)*)\\|\\s*$");
	private static final String UNCOMMITTED = "uncommitted";

	public static void main(String[] args) throws Exception {
		List<EffectDefinition> effects = EffectRegistry.all();
		Map<String, String> introduced = introducedBy();
		Map<String, String> tested = testedCells();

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
		int untested = 0;
		for (EffectDefinition e : effects) {
			String commit = introduced.getOrDefault(e.id(), UNCOMMITTED);
			String cell = tested.getOrDefault(e.id(), commit.equals(newest) ? "untested" : "");
			if (cell.equals("untested")) {
				untested++;
			}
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

		String doc = """
				<!-- GENERATED FILE. Regenerate with: ./gradlew effectsDoc   (Windows: .\\gradlew effectsDoc) -->

				# Effects

				**Regenerate with `./gradlew effectsDoc`** (Windows: `.\\gradlew effectsDoc`). Generated from
				`EffectRegistry` by `EffectsDoc` in `src/harness`. Don't edit the table by hand, except the last column.

				**In-game tested** is the playtest checklist, and it is yours to fill in: regenerating keeps what is
				there. `untested` marks the newest batch in the registry's git history. An empty cell means nothing
				has been recorded, not that the effect was tested.

				**Introduced in** is the first commit where the effect's id appears in `EffectRegistry.java`, so a
				renamed id points at its rename.

				%d effects.

				| Id | Name | Phase | Entropy | Category | Counterplay | Description | Introduced in | In-game tested |
				|---|---|---|---|---|---|---|---|---|
				""".formatted(effects.size()) + rows;

		Files.createDirectories(OUT.getParent());
		Files.writeString(OUT, doc);
		System.out.println("Wrote " + OUT + ": " + effects.size() + " effects, " + untested + " marked untested");
	}

	/** A pipe would end the table cell early. */
	private static String cell(String text) {
		return text.replace("|", "\\|");
	}

	/** Effect id to the first commit that added a {@code register("id"} line for it, oldest first. */
	private static Map<String, String> introducedBy() throws IOException, InterruptedException {
		// A shallow clone would credit every effect to its one commit, so refuse instead of lying.
		if (git("rev-parse", "--is-shallow-repository").strip().equals("true")) {
			throw new IllegalStateException("Shallow clone: run `git fetch --unshallow` first");
		}
		Map<String, String> introduced = new LinkedHashMap<>();
		String commit = null;
		for (String line : git("log", "--reverse", "--topo-order", "-p", "--no-color", "--abbrev=7",
				"--format=commit %h", "--", REGISTRY).lines().toList()) {
			if (line.startsWith("commit ")) {
				commit = line.substring("commit ".length());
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

	/** The hand-written last column of the existing file, by effect id. */
	private static Map<String, String> testedCells() throws IOException {
		Map<String, String> cells = new HashMap<>();
		if (Files.exists(OUT)) {
			for (String line : Files.readAllLines(OUT)) {
				Matcher row = ROW.matcher(line);
				if (row.matches()) {
					cells.put(row.group(1), row.group(2).strip());
				}
			}
		}
		return cells;
	}

	private EffectsDoc() {}
}
