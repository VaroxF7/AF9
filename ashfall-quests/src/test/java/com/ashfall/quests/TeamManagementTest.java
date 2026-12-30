package com.ashfall.quests;

import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.team.QuestTeam;
import com.ashfall.quests.team.TeamColor;
import com.ashfall.quests.team.TeamDelta;
import com.ashfall.quests.team.TeamRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TeamManagementTest {

    @Test
    void soloAutoJoinPartyLifecycleAndIncrementalDeltaReplication() {
        TeamRegistry server = new TeamRegistry();
        TeamRegistry clientMirror = new TeamRegistry();
        List<TeamDelta> emitted = new ArrayList<>();
        server.addDeltaListener(delta -> {
            emitted.add(delta);
            clientMirror.applyDelta(delta);
        });

        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID carol = UUID.randomUUID();

        // Auto solo teams on join
        QuestTeam aliceSolo = server.ensureSoloTeam(alice, "Alice");
        QuestTeam bobSolo = server.ensureSoloTeam(bob, "Bob");
        assertFalse(aliceSolo.isParty());
        assertEquals(alice, aliceSolo.teamId());
        assertEquals(bob, bobSolo.teamId());

        // Alice creates party
        var created = server.createParty(alice, "Alice", "Ashfall Pioneers");
        assertTrue(created.success());
        QuestTeam party = created.value();
        assertNotNull(party);
        assertTrue(party.isParty());
        assertEquals(alice, party.ownerId());
        assertEquals(party.teamId(), server.getTeamIdOrSelf(alice));

        // Duplicate name rejected
        assertFalse(server.createParty(bob, "Bob", "ashfall pioneers").success());

        // Invite & accept
        assertTrue(server.invite(alice, bob).success());
        assertTrue(server.acceptInvite(bob, "Bob", null).success());
        assertEquals(party.teamId(), server.getTeamIdOrSelf(bob));
        assertTrue(party.hasMember(alice) && party.hasMember(bob));

        // Non-owner cannot change color or kick
        assertFalse(server.setColor(bob, TeamColor.GOLD).success());
        assertFalse(server.kick(bob, alice, "Alice").success());

        // Owner changes color
        assertTrue(server.setColor(alice, TeamColor.GOLD).success());
        assertEquals(TeamColor.GOLD, party.color());

        // Invite Carol, accept, then kick Carol
        server.ensureSoloTeam(carol, "Carol");
        assertTrue(server.invite(alice, carol).success());
        assertTrue(server.acceptInvite(carol, "Carol", "Ashfall Pioneers").success());
        assertTrue(server.kick(alice, carol, "Carol").success());
        assertEquals(carol, server.getTeamIdOrSelf(carol));

        // Owner leaves -> ownership transfers to Bob
        assertTrue(server.leave(alice, "Alice").success());
        assertEquals(alice, server.getTeamIdOrSelf(alice));
        assertEquals(bob, party.ownerId());

        // Last member Bob leaves -> party dissolved
        assertTrue(server.leave(bob, "Bob").success());
        assertTrue(server.getTeam(party.teamId()).isEmpty());
        assertEquals(bob, server.getTeamIdOrSelf(bob));

        // Client mirror replicated all incremental deltas identically
        assertFalse(emitted.isEmpty());
        assertEquals(server.getTeamIdOrSelf(alice), clientMirror.getTeamIdOrSelf(alice));
        assertEquals(server.getTeamIdOrSelf(bob), clientMirror.getTeamIdOrSelf(bob));
        assertEquals(server.getTeamIdOrSelf(carol), clientMirror.getTeamIdOrSelf(carol));
        assertTrue(clientMirror.getTeam(party.teamId()).isEmpty());
    }

    @Test
    void sharedTeamProgressMergesOnPartyJoinAndTracksPerPlayerClaims() {
        QuestDefinition q1 = new QuestDefinition(
                "Q1", 0, 0, 1, null, "Start", null, List.of(), null, 1,
                List.of(), List.of(), 0, false, false, false, false, false, false, false, false, false, 0, "linear",
                List.of(new QuestTask.CheckmarkTask("T1", "Check", null, false, false)),
                List.of(
                        new QuestReward.XpReward("R_PERSONAL", "XP", false, false, 100, 0),
                        new QuestReward.XpReward("R_TEAM", "Team XP", false, true, 500, 0)
                )
        );
        ChapterDefinition ch = new ChapterDefinition(
                "C1", "start", "G1", 0, "Start", List.of(), null, "circle", false, "linear",
                List.of(q1), List.of(), List.of()
        );
        QuestBook book = new QuestBook(1, "Test", "circle", false, "linear", List.of(), List.of(ch), Map.of());
        TeamRegistry teams = new TeamRegistry();
        QuestProgressEngine engine = new QuestProgressEngine(book, teams);

        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        teams.ensureSoloTeam(alice, "Alice");
        teams.ensureSoloTeam(bob, "Bob");

        // Alice completes Q1 solo
        assertTrue(engine.completeCheckmark(alice, "T1"));
        assertTrue(engine.getProgressForPlayer(alice).isQuestCompleted("Q1"));
        assertFalse(engine.getProgressForPlayer(bob).isQuestCompleted("Q1"));

        // Alice creates party (her solo progress merges into party) and Bob joins
        assertTrue(teams.createParty(alice, "Alice", "Co-op").success());
        assertTrue(teams.invite(alice, bob).success());
        assertTrue(teams.acceptInvite(bob, "Bob", "Co-op").success());

        // Bob immediately shares Q1 completion!
        assertTrue(engine.getProgressForPlayer(bob).isQuestCompleted("Q1"));

        // Personal reward can be claimed by BOTH Alice and Bob once each
        assertTrue(engine.claimReward(alice, "R_PERSONAL").success());
        assertFalse(engine.claimReward(alice, "R_PERSONAL").success());
        assertTrue(engine.claimReward(bob, "R_PERSONAL").success());

        // Team reward can only be claimed once across the entire team
        assertTrue(engine.claimReward(alice, "R_TEAM").success());
        assertFalse(engine.claimReward(bob, "R_TEAM").success());
    }
}
