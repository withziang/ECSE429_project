package performance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Random;
import java.util.StringJoiner;

/** Random titles, descriptions and flags for the objects the experiments create and change. */
final class RandomData {

    private static final String[] WORDS = {
        "lab", "quiz", "essay", "report", "reading", "project", "exam", "notes",
        "review", "draft", "slides", "assignment", "midterm", "tutorial", "summary", "outline",
    };
    private static final int TITLE_WORDS = 2;
    private static final int DESCRIPTION_WORDS = 6;
    private static final int TITLE_NUMBER_LIMIT = 1000;

    private static final Random RANDOM = new Random();
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private RandomData() {
    }

    /** Body for a new object of the resource, with every field the resource has. */
    static String createBody(String resource) {
        ObjectNode body = titleAndDescription();
        switch (resource) {
            case "todos" -> body.put("doneStatus", RANDOM.nextBoolean());
            case "projects" -> {
                body.put("completed", RANDOM.nextBoolean());
                body.put("active", RANDOM.nextBoolean());
            }
            default -> {
                // categories only have a title and a description
            }
        }
        return body.toString();
    }

    /** Body that gives an existing object a new title and description. */
    static String changeBody() {
        return titleAndDescription().toString();
    }

    private static ObjectNode titleAndDescription() {
        ObjectNode body = JSON_MAPPER.createObjectNode();
        body.put("title", words(TITLE_WORDS) + " " + RANDOM.nextInt(TITLE_NUMBER_LIMIT));
        body.put("description", words(DESCRIPTION_WORDS));
        return body;
    }

    private static String words(int count) {
        StringJoiner words = new StringJoiner(" ");
        for (int i = 0; i < count; i++) {
            words.add(WORDS[RANDOM.nextInt(WORDS.length)]);
        }
        return words.toString();
    }
}
