-- New users get 5 articles per day by default (issue #14). Existing rows keep their limit:
-- it was either chosen by the user or set before any real users existed.
ALTER TABLE users ALTER COLUMN daily_article_limit SET DEFAULT 5;
