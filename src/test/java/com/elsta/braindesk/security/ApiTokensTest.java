package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.Location;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ApiTokensTest {

    @Test
    void generatedTokensHaveTheExpectedShapeAndAreUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String t = ApiTokens.generate();
            assertTrue(t.startsWith("bd_"), t);
            assertEquals(43, t.length(), t);
            assertTrue(ApiTokens.looksLikeToken(t), t);
            assertTrue(seen.add(t), "duplicate token");
        }
    }

    @Test
    void rejectsAnythingThatIsNotOurToken() {
        assertFalse(ApiTokens.looksLikeToken(null));
        assertFalse(ApiTokens.looksLikeToken(""));
        assertFalse(ApiTokens.looksLikeToken("bd_short"));
        assertFalse(ApiTokens.looksLikeToken("eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxIn0.sig"));
        String ok = ApiTokens.generate();
        assertFalse(ApiTokens.looksLikeToken(ok.replace("bd_", "xx_")));
        assertFalse(ApiTokens.looksLikeToken(ok.substring(0, 42) + "%"));
    }

    @Test
    void hashIsStableHexSha256() {
        String h = ApiTokens.hash("bd_test");
        assertEquals(64, h.length());
        assertTrue(h.matches("[0-9a-f]{64}"));
        assertEquals(h, ApiTokens.hash("bd_test"));
        assertNotEquals(h, ApiTokens.hash("bd_tesT"));
    }

    @Test
    void machinePathsGetA401InsteadOfALoginRedirect() {
        assertTrue(ApiTokenAuthMechanism.isMachinePath("/mcp"));
        assertTrue(ApiTokenAuthMechanism.isMachinePath("/mcp/sse"));
        assertTrue(ApiTokenAuthMechanism.isMachinePath("/api/v1/kb/search"));
        assertFalse(ApiTokenAuthMechanism.isMachinePath("/"));
        assertFalse(ApiTokenAuthMechanism.isMachinePath("/mcpx"));
        assertFalse(ApiTokenAuthMechanism.isMachinePath("/kb"));
        assertFalse(ApiTokenAuthMechanism.isMachinePath(null));
    }

    @Test
    void assistantFilterNeverIncludesConfidentialArticles() {
        Viewer v = new Viewer(7, Location.KAINDORF, Set.of("g1"), false, Map.of());
        String normal = new VisibilityFilter(v).where("a");
        String assistant = VisibilityFilter.forAssistant(v).where("a");
        assertFalse(normal.contains("<> 'CONFIDENTIAL'"));
        assertTrue(assistant.startsWith("(a.visibility <> 'CONFIDENTIAL' AND ("), assistant);
        assertTrue(VisibilityFilter.forAssistant(v).excludesConfidential());
        assertFalse(new VisibilityFilter(v).excludesConfidential());
        assertBalanced(normal);
        assertBalanced(assistant);
    }

    private static void assertBalanced(String sql) {
        int depth = 0;
        for (char c : sql.toCharArray()) {
            if (c == '(') depth++;
            if (c == ')') depth--;
            assertTrue(depth >= 0, sql);
        }
        assertEquals(0, depth, sql);
    }
}
