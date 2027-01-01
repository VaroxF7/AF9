package com.ashfall.quests;

import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.engine.QuestState;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestLink;
import com.ashfall.quests.model.QuestTask;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DependencyGraphTest {

    private static QuestDefinition quest(
            String id,
            List<String> deps,
            int minReq,
            boolean optional,
            boolean invisible,
            boolean hideUntilDepsVisible,
            List<QuestTask> tasks
    ) {
        return new QuestDefinition(
                id, 0, 0, 1, null, id, null, List.of(), null, 1,
                deps, List.of(), minReq, optional, invisible, false, false, false, hideUntilDepsVisible,
                false, false, false, 0, "linear", tasks, List.of()
        );
    }

    @Test
    void evaluatesAndOrOptionalTaskAndLinkDependencies() {
        QuestDefinition a = quest("A", List.of(), 0, false, false, false,
                List.of(new QuestTask.CheckmarkTask("TA", "A", null, false, false)));
        QuestDefinition b = quest("B", List.of(), 0, false, false, false,
                List.of(new QuestTask.CheckmarkTask("TB", "B", null, false, false)));
        QuestDefinition opt = quest("OPT", List.of(), 0, true, false, false,
                List.of(new QuestTask.CheckmarkTask("TOPT", "OPT", null, false, false)));

        // AND quest requiring A, B and OPT: an optional quest still has to be done where another quest needs it
        QuestDefinition andQuest = quest("AND_Q", List.of("A", "B", "OPT"), 0, false, false, false,
                List.of(new QuestTask.CheckmarkTask("TAND", "AND", null, false, false)));

        // OR quest requiring at least 1 of A or B
        QuestDefinition orQuest = quest("OR_Q", List.of("A", "B"), 1, false, false, false,
                List.of(new QuestTask.CheckmarkTask("TOR", "OR", null, false, false)));

        // Task-level dependency on TB
        QuestDefinition taskDepQuest = quest("TASK_DEP", List.of("TB"), 0, false, false, false,
                List.of(new QuestTask.CheckmarkTask("TTD", "TD", null, false, false)));

        // Link dependency on LINK_A -> A
        QuestLink linkA = new QuestLink("LINK_A", "A", 1, 1);
        QuestDefinition linkDepQuest = quest("LINK_DEP", List.of("LINK_A"), 0, false, false, false,
                List.of(new QuestTask.CheckmarkTask("TLD", "LD", null, false, false)));

        // Secret quest that is only shown once it is completed
        QuestDefinition secret = quest("SECRET", List.of("A"), 0, false, true, false,
                List.of(new QuestTask.CheckmarkTask("TS", "S", null, false, false)));

        ChapterDefinition ch = new ChapterDefinition(
                "CH1", "ch1", "G1", 0, "Test", List.of(), null, "circle", false, "linear",
                List.of(a, b, opt, andQuest, orQuest, taskDepQuest, linkDepQuest, secret),
                List.of(linkA),
                List.of()
        );
        QuestBook book = new QuestBook(1, "Test", "circle", false, "linear", List.of(), List.of(ch), Map.of());
        DependencyGraph graph = new DependencyGraph(book);
        TeamQuestProgress prog = new TeamQuestProgress(UUID.randomUUID());

        assertTrue(graph.findCycles().isEmpty());

        // Initially A, B available; AND, OR, TASK_DEP, LINK_DEP locked; SECRET invisible
        assertEquals(QuestState.AVAILABLE, graph.evaluateState(a, prog));
        assertEquals(QuestState.LOCKED, graph.evaluateState(andQuest, prog));
        assertEquals(QuestState.LOCKED, graph.evaluateState(orQuest, prog));
        assertEquals(QuestState.LOCKED, graph.evaluateState(taskDepQuest, prog));
        assertEquals(QuestState.LOCKED, graph.evaluateState(linkDepQuest, prog));
        assertFalse(graph.isVisible(secret, prog));

        // Complete A: OR unlocks, LINK_DEP unlocks, SECRET stays hidden, AND still locked (needs B)
        prog.markQuestCompleted("A", 1L);
        assertEquals(QuestState.AVAILABLE, graph.evaluateState(orQuest, prog));
        assertEquals(QuestState.AVAILABLE, graph.evaluateState(linkDepQuest, prog));
        assertFalse(graph.isVisible(secret, prog));
        assertEquals(QuestState.LOCKED, graph.evaluateState(andQuest, prog));

        // Complete task TB only (even before B is marked complete): TASK_DEP unlocks
        prog.setTaskProgress("TB", 1L);
        assertEquals(QuestState.AVAILABLE, graph.evaluateState(taskDepQuest, prog));

        // Complete B and OPT: AND unlocks
        prog.markQuestCompleted("B", 2L);
        assertEquals(QuestState.LOCKED, graph.evaluateState(andQuest, prog));
        prog.markQuestCompleted("OPT", 2L);
        assertEquals(QuestState.AVAILABLE, graph.evaluateState(andQuest, prog));

        prog.markQuestCompleted("SECRET", 3L);
        assertTrue(graph.isVisible(secret, prog));
    }

    @Test
    void detectsDependencyCycles() {
        QuestDefinition q1 = quest("Q1", List.of("Q2"), 0, false, false, false,
                List.of(new QuestTask.CheckmarkTask("T1", "1", null, false, false)));
        QuestDefinition q2 = quest("Q2", List.of("Q1"), 0, false, false, false,
                List.of(new QuestTask.CheckmarkTask("T2", "2", null, false, false)));
        ChapterDefinition ch = new ChapterDefinition(
                "CH1", "ch1", "G1", 0, "Cycle", List.of(), null, "circle", false, "linear",
                List.of(q1, q2), List.of(), List.of()
        );
        QuestBook book = new QuestBook(1, "Test", "circle", false, "linear", List.of(), List.of(ch), Map.of());
        DependencyGraph graph = new DependencyGraph(book);

        assertFalse(graph.findCycles().isEmpty(), "Expected cycle Q1 -> Q2 -> Q1 to be detected");
    }
}
