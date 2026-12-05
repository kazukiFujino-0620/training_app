SELECT r.*, u.user_Name AS acted_by_name
FROM injury_record_revisions r
LEFT JOIN users u ON u.id = r.acted_by
WHERE r.injury_record_id = /* injuryRecordId */0
ORDER BY r.acted_at DESC, r.id DESC
