SELECT n.*, cu.user_Name AS created_by_name, uu.user_Name AS updated_by_name
FROM coaching_notes n
LEFT JOIN users cu ON cu.id = n.created_by
LEFT JOIN users uu ON uu.id = n.updated_by
WHERE n.member_user_id = /* memberUserId */0
  AND n.deleted_at IS NULL
ORDER BY n.created_at DESC, n.id DESC
