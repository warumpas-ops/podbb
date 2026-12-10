package com.podbb.app;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class PodcastSearchLiveTest {

    @Test
    public void testItunesEpisodesFallback() throws Exception {
        RssFetcher.FeedResult feed = RssFetcher.fetchEpisodesFromItunes("1896814771");
        assertNotNull(feed);
        assertFalse("Expected episodes from iTunes lookup", feed.episodes.isEmpty());
        assertNotNull(feed.episodes.get(0).audioUrl);
        assertTrue(feed.episodes.get(0).audioUrl.startsWith("http"));
    }

    @Test
    public void testBuzzsproutFeed() throws Exception {
        String xml = HttpHelper.fetchString("https://rss.buzzsprout.com/2620738.rss");
        assertNotNull(xml);
        assertTrue("Expected RSS XML, got len=" + xml.length(), xml.contains("<rss") || xml.contains("<channel"));
    }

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
        String[] queries = {"joe rogan", "huberman", "npr"};
        int tlsFailures = 0;
        int okCount = 0;
        StringBuilder errs = new StringBuilder();

        for (String q : queries) {
            List<Podcast> results = PodcastSearchEngine.search(q);
            assertNotNull(results);
            assertFalse("Expected non-empty results for " + q, results.isEmpty());

            for (int i = 0; i < Math.min(3, results.size()); i++) {
                Podcast p = results.get(i);
                try {
                    String feed = HttpHelper.fetchString(p.feedUrl);
                    if (feed.length() > 100) okCount++;
                } catch (Exception e) {
                    String msg = String.valueOf(e.getMessage());
                    if (!msg.startsWith("HTTP 4")) {
                        tlsFailures++;
                        errs.append("FEED FAIL ").append(p.feedUrl).append(": ").append(e).append("\n");
                    }
                }
                if (p.imageUrl != null && !p.imageUrl.isEmpty()) {
                    try {
                        java.net.HttpURLConnection conn = HttpHelper.openWithRedirects(p.imageUrl);
                        int code = conn.getResponseCode();
                        conn.disconnect();
                        if (code >= 200 && code < 300) okCount++;
                    } catch (Exception e) {
                        tlsFailures++;
                        errs.append("COVER FAIL ").append(p.imageUrl).append(": ").append(e).append("\n");
                    }
                }
            }
        }
        assertTrue("Expected working feeds/covers, got " + okCount, okCount >= 10);
        assertEquals(errs.toString(), 0, tlsFailures);
    }
}
