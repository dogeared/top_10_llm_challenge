-- Per-event chatbot theme: the freeform role the Gauntlet chatbot plays (e.g. "you're a helpful
-- weather chatbot"). NULL keeps the built-in default theme, so existing events are unchanged.
ALTER TABLE events ADD COLUMN chatbot_theme VARCHAR(500);
