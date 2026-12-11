-- Automated paper trades reference user zero. Keep the foreign key intact.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM users WHERE id = 0 AND role IS DISTINCT FROM 'SYSTEM') THEN
        RAISE EXCEPTION 'Reserved paper user ID 0 already belongs to a different account';
    END IF;
    INSERT INTO users (id, name, email, password_hash, role)
    VALUES (0, 'System paper ledger', 'system-paper@quantedge.invalid', '!', 'SYSTEM')
    ON CONFLICT (id) DO NOTHING;
END $$;
