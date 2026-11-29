---
name: my-quests-and-badges
description: "Quests and badges: the quests (challenges) open to the user or announced by them, and the badges they unlocked or can unlock."
allowed-tools: "list_quests list_my_announcements list_my_realizations get_my_gamification_score list_campaigns list_campaign_badges"
metadata:
  exo-agents: "COMPLETION"
  exo-optional-tools: "list_my_announcements list_my_realizations"
  exo-title: "My quests and badges"
  exo-version: "1"
  exo-examples: "Do I have any open quests or badges? Which challenges can I take on? Have I unlocked a badge yet? Quelles quêtes sont ouvertes pour moi ? Quels badges puis-je obtenir ?"
---
QUESTS AND BADGES
- Points, rank, the leaderboard and kudos are not this skill's: answer them with their own tools, as without it, and skip every step below.
- An open quest is an enabled MANUAL quest (a challenge the user announces), or a quest the user announced that is still waiting for validation. AUTOMATIC quests are earned by platform events and the user opens nothing: never count or list them as open quests; at most say in one line that the campaigns also award points automatically for actions such as two of their titles.
- First, all in one round: list_quests with type MANUAL, status ENABLED and limit 50; list_my_announcements; list_my_realizations; get_my_gamification_score (the user's points per campaign); list_campaigns with limit 50.
- Then, in one round, list_campaign_badges once for each campaign list_campaigns returned.
- No tool says which badges the user holds. A badge is unlocked by points when the user's points in its campaign, from get_my_gamification_score, reach its needed score: say it that way ("unlocked by points"), and give the next badge with the points still missing. Never say the user holds a badge otherwise. A campaign with no badges: say it has none to earn.
- Completed quests (list_my_realizations) are not open: name them in one line after the open ones.
- No open quest and no badge: say so plainly first ("no open quest, no badge"), then the campaigns in one line.
- Link each quest and campaign with its url or campaign_url field. Never call list_quests without type, nor once per campaign.
- A tool these steps name that is not among your tools is skipped: answer from the calls you could make and say what you could not read.
