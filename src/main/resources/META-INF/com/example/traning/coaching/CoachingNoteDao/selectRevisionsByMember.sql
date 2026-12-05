SELECT r.*, u.user_Name AS acted_by_name
FROM coaching_note_revisions r
JOIN coaching_notes n ON n.id = r.note_id
LEFT JOIN users u ON u.id = r.acted_by
WHERE n.member_user_id = /* memberUserId */0
ORDER BY r.acted_at DESC, r.id DESC
