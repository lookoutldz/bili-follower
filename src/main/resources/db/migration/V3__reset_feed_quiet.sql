-- quiet_since values so far come from SYNC_FEED runs that treated the end of Bilibili's capped feed history as
-- reaching the lookback cutoff. Clear them; the next feed sync and uploads checks set them again.
UPDATE follower SET quiet_since = NULL;
