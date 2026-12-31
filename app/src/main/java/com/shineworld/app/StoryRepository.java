package com.shineworld.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class StoryRepository {
    private static final String BASE = "https://qqmvhfabsnhhckvadvrd.supabase.co";
    private static final String KEY = "sb_publishable_B4Z9v9UCHHQYrn8NEQ5BTw_HF9KoN3s";
    private final String token;

    StoryRepository(String accessToken) { token = accessToken; }

    JSONArray loadStories() throws Exception {
        String select = "id,user_id,author_name,body,created_at,is_hidden,story_likes(user_id),story_comments(id,story_id,user_id,parent_comment_id,author_name,body,created_at,is_hidden)";
        String path = "/rest/v1/stories?select=" + URLEncoder.encode(select, "UTF-8")
            + "&is_hidden=eq.false&order=created_at.desc&limit=50";
        return new JSONArray(call(path, "GET", null));
    }

    void publish(String author, String body) throws Exception {
        JSONObject row = new JSONObject();
        row.put("user_id", userId());
        row.put("author_name", author);
        row.put("body", body);
        JSONObject wrapper = new JSONObject();
        // user_id is supplied by the authenticated session; caller passes it in author/body only.
        row.remove("user_id");
        row.put("author_name", author);
        row.put("body", body);
        call("/rest/v1/stories", "POST", new JSONArray().put(row).toString());
    }

    void publish(String userId, String author, String body, boolean ignored) throws Exception {
        JSONObject row = new JSONObject();
        row.put("user_id", userId);
        row.put("author_name", author);
        row.put("body", body);
        call("/rest/v1/stories", "POST", new JSONArray().put(row).toString());
    }

    void toggleLike(String storyId, String userId, boolean liked) throws Exception {
        if (liked) {
            call("/rest/v1/story_likes?story_id=eq." + enc(storyId) + "&user_id=eq." + enc(userId), "DELETE", null);
        } else {
            JSONObject row = new JSONObject();
            row.put("story_id", storyId); row.put("user_id", userId);
            call("/rest/v1/story_likes", "POST", new JSONArray().put(row).toString());
        }
    }

    void addComment(String storyId, String userId, String author, String body) throws Exception {
        JSONObject row = new JSONObject();
        row.put("story_id", storyId); row.put("user_id", userId);
        row.put("author_name", author); row.put("body", body);
        call("/rest/v1/story_comments", "POST", new JSONArray().put(row).toString());
    }

    private String call(String path, String method, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method); c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Prefer", "return=representation");
        if (body != null) {
            c.setDoOutput(true);
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int status = c.getResponseCode();
        InputStream in = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
        StringBuilder result = new StringBuilder();
        if (in != null) try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line; while ((line = reader.readLine()) != null) result.append(line);
        }
        c.disconnect();
        if (status < 200 || status >= 300) throw new Exception("Stories request failed (" + status + "): " + result);
        return result.toString();
    }

    private String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }
    private String userId() { return ""; }
}
