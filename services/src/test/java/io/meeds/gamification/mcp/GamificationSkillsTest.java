/*
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2026 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package io.meeds.gamification.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

import org.junit.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The skill this module ships, found the way the assistant finds it: every
 * {@code ai-skills.json} on the classpath, then {@code skills/<name>/SKILL.md}
 * resolved against that index's URL (the {@code AiSkillRegistry} loader path
 * every add-on's index takes), and checked against the rules the assistant
 * applies at start, so that a broken skill fails the build instead of being
 * skipped with a WARN (EXO-95698).
 */
public class GamificationSkillsTest {

  private static final String     SKILLS_INDEX   = "ai-skills.json";

  private static final String     DEFINITIONS    = "ai-tool-definitions.json";

  private static final String     SKILL          = "my-quests-and-badges";

  private static final String     ADDON          = "Gamification";

  private static final Pattern    NAME_PATTERN   = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

  private static final int        MAX_NAME       = 64;

  private static final int        MAX_DESCRIPTION = 1024;

  private static final int        MAX_SKILL_TEXT = 12000;

  /**
   * This module's English chat bundle, where the assistant reads a shipped
   * skill's title in the reader's language (EXO-95865) and Crowdin translates
   * it; read by path, so that another add-on's bundle of the same name on the
   * classpath cannot stand in for it.
   */
  private static final Path       CHAT_BUNDLE    = Path.of("src", "main", "resources", "locale", "portlet", "AiAgentChat_en.properties");

  /** The key of a shipped skill's title in the chat bundle, as the assistant reads it. */
  private static final String     SKILL_TITLE_KEY = "AiAgentChat.skill.%s.title";

  private static final JsonMapper JSON_MAPPER    = JsonMapper.builder().build();

  private static final YAMLMapper YAML_MAPPER    = YAMLMapper.builder().build();

  /**
   * The index is found among every {@code ai-skills.json} of the classpath,
   * names the add-on and lists the skill, whose SKILL.md resolves against the
   * index's own URL.
   */
  @Test
  public void testIndexIsFoundOnTheClasspathAndResolvesTheSkill() throws IOException {
    URL index = findOwnIndex();
    JsonNode root = JSON_MAPPER.readTree(read(index));
    assertEquals(ADDON, root.get("addon").stringValue());
    List<String> names = new ArrayList<>();
    root.get("skills").forEach(node -> names.add(node.stringValue()));
    assertEquals(List.of(SKILL), names);
    assertNotNull(read(skillUrl(index, SKILL)));
  }

  /**
   * The frontmatter passes the assistant's rules: its name is its directory's,
   * the description fits, every metadata value is a string, the skill goes to
   * EVA alone by similarity (never always applied), and the body fits the
   * per-skill budget.
   */
  @Test
  public void testFrontmatterPassesTheAssistantRules() throws IOException {
    Skill skill = readSkill();
    String name = skill.frontmatter().get("name").stringValue();
    assertEquals(SKILL, name);
    assertTrue(NAME_PATTERN.matcher(name).matches());
    assertTrue(name.length() <= MAX_NAME);
    String description = skill.frontmatter().get("description").stringValue();
    assertFalse(description.isBlank());
    assertTrue(description.length() <= MAX_DESCRIPTION);
    JsonNode metadata = skill.frontmatter().get("metadata");
    assertTrue(metadata.isObject());
    metadata.properties().forEach(entry -> assertTrue("metadata." + entry.getKey() + " must be a string", entry.getValue().isString()));
    assertEquals("COMPLETION", metadata.get("exo-agents").stringValue());
    assertTrue(metadata.get("exo-always") == null || "false".equals(metadata.get("exo-always").stringValue()));
    assertFalse(skill.body().isBlank());
    assertTrue(skill.body().length() <= MAX_SKILL_TEXT);
  }

  /**
   * Every skill the index lists has its title in the English chat bundle
   * (EXO-95865), where Crowdin translates it, and that title is the skill
   * file's own exo-title, so an English reader reads the same title through
   * either. Mutants: the key removed; the title changed in one place only.
   */
  @Test
  public void testEverySkillHasItsTitleInTheEnglishBundle() throws IOException {
    Properties bundle = new Properties();
    try (Reader reader = Files.newBufferedReader(CHAT_BUNDLE, StandardCharsets.UTF_8)) {
      bundle.load(reader);
    }
    URL index = findOwnIndex();
    JsonNode skills = JSON_MAPPER.readTree(read(index)).get("skills");
    assertFalse(skills.isEmpty());
    for (JsonNode node : skills) {
      String name = node.stringValue();
      String file = read(skillUrl(index, name));
      int end = file.indexOf("\n---", 4);
      assertTrue(name + " has no frontmatter", file.startsWith("---\n") && end > 0);
      JsonNode title = YAML_MAPPER.readTree(file.substring(4, end)).path("metadata").path("exo-title");
      assertTrue(name + " has no exo-title", title.isString());
      assertEquals(name + " has another title in the English bundle",
                   title.stringValue(),
                   bundle.getProperty(SKILL_TITLE_KEY.formatted(name)));
    }
  }

  /**
   * Every tool the skill names is a read tool this module defines, and its
   * optional tools are among its allowed ones: a write tool would raise a
   * card from a question.
   */
  @Test
  public void testAllowedToolsAreThisModuleReadTools() throws IOException {
    Skill skill = readSkill();
    Map<String, Boolean> approvalByTool = readToolApprovals();
    List<String> allowed = words(skill.frontmatter().get("allowed-tools").stringValue());
    assertFalse(allowed.isEmpty());
    for (String tool : allowed) {
      assertTrue(tool + " is not a gamification tool", approvalByTool.containsKey(tool));
      assertFalse(tool + " is a write tool", approvalByTool.get(tool));
      assertTrue(tool + " is not named in the body", skill.body().contains(tool));
    }
    List<String> optional = words(skill.frontmatter().get("metadata").get("exo-optional-tools").stringValue());
    assertTrue(allowed.containsAll(optional));
  }

  /**
   * The rules the answer depends on: automatic quests are never open quests,
   * quests are read once as MANUAL and enabled, a badge is said unlocked by
   * points only, a plain « no open quest, no badge » comes first, and points,
   * rank, leaderboard and kudos questions skip the steps. The examples carry
   * the measured question and a French one. Mutants: each of those lines
   * removed.
   */
  @Test
  public void testBodyCarriesTheQuestAndBadgeRules() throws IOException {
    Skill skill = readSkill();
    String body = skill.body();
    assertTrue(body.contains("AUTOMATIC quests are earned by platform events"));
    assertTrue(body.contains("never count or list them as open quests"));
    assertTrue(body.contains("list_quests with type MANUAL, status ENABLED and limit 50"));
    assertTrue(body.contains("Never call list_quests without type, nor once per campaign."));
    assertTrue(body.contains("(\"unlocked by points\")"));
    assertTrue(body.contains("Never say the user holds a badge otherwise."));
    assertTrue(body.contains("(\"no open quest, no badge\")"));
    assertTrue(body.contains("Points, rank, the leaderboard and kudos are not this skill's"));
    String examples = skill.frontmatter().get("metadata").get("exo-examples").stringValue();
    assertTrue(examples.contains("Do I have any open quests or badges?"));
    assertTrue(examples.contains("Quelles quêtes sont ouvertes pour moi ?"));
  }

  /**
   * @return this module's index among every {@code ai-skills.json} of the
   *         classpath: the one listing this module's skill
   */
  private URL findOwnIndex() throws IOException {
    List<URL> indexes = Collections.list(getClass().getClassLoader().getResources(SKILLS_INDEX));
    for (URL index : indexes) {
      if (read(index).contains("\"" + SKILL + "\"")) {
        return index;
      }
    }
    throw new AssertionError("No " + SKILLS_INDEX + " on the classpath lists " + SKILL + ": " + indexes);
  }

  /**
   * @param index an index URL
   * @param name a skill name
   * @return the skill's SKILL.md URL, resolved as the assistant resolves it
   */
  private static URL skillUrl(URL index, String name) throws IOException {
    return new URL(index, "skills/" + name + "/SKILL.md"); // NOSONAR: the jar: scheme is opaque to URI#resolve
  }

  /**
   * @return the skill's frontmatter and body, split on its '---' lines
   */
  private Skill readSkill() throws IOException {
    String content = read(skillUrl(findOwnIndex(), SKILL));
    assertTrue(content.startsWith("---\n"));
    int end = content.indexOf("\n---\n", 4);
    assertTrue("frontmatter has no closing '---' line", end > 0);
    JsonNode frontmatter = YAML_MAPPER.readTree(content.substring(4, end));
    assertTrue(frontmatter.isObject());
    return new Skill(frontmatter, content.substring(end + 5).strip());
  }

  /**
   * @return whether each tool this module defines asks for approval, by name
   */
  private Map<String, Boolean> readToolApprovals() throws IOException {
    Map<String, Boolean> result = new HashMap<>();
    try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(DEFINITIONS)) {
      assertNotNull(inputStream);
      JSON_MAPPER.readTree(inputStream)
                 .get("tools")
                 .forEach(tool -> result.put(tool.get("name").stringValue(),
                                             tool.has("require_approval") && tool.get("require_approval").asBoolean()));
    }
    return result;
  }

  /**
   * @param value a space-separated list
   * @return its words
   */
  private static List<String> words(String value) {
    return value == null || value.isBlank() ? List.of() : Arrays.asList(value.strip().split("\\s+"));
  }

  /**
   * @param url a URL
   * @return its UTF-8 text
   */
  private static String read(URL url) throws IOException {
    try (InputStream inputStream = url.openStream()) {
      return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  /**
   * A SKILL.md split in two.
   *
   * @param frontmatter its YAML frontmatter
   * @param body its Markdown body
   */
  private record Skill(JsonNode frontmatter, String body) {
  }
}
