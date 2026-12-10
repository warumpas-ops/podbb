package com.podbb.app;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class PodcastSearchLiveTest {

    @Test
    public void testItunesSearchLiveTls() throws Exception {
        String json = HttpHelper.fetchString("https://itunes.apple.com/search?term=joe+rogan&entity=podcast&limit=5");
        assertNotNull(json);
        assertTrue("Expected results in iTunes JSON", json.contains("resultCount"));
    }

    @Test
    public void testFyydSearchLiveTls() throws Exception {
        String json = HttpHelper.fetchString("https://api.fyyd.de/0.2/search/podcast?title=joe+rogan&count=5");
        assertNotNull(json);
        assertTrue("Expected data in fyyd JSON", json.contains("data"));
    }

    @Test
    public void testPodcastSearchEngine() throws Exception {
        List<Podcast> results = PodcastSearchEngine.search("lex fridman");
        assertNotNull(results);
        assertFalse("Expected non-empty podcast search results", results.isEmpty());
        assertNotNull(results.get(0).feedUrl);
        assertFalse(results.get(0).feedUrl.isEmpty());
    }
}
