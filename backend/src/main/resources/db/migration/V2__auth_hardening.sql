-- Case-insensitive uniqueness so register races and lower(email) lookups are safe and indexed.
CREATE UNIQUE INDEX users_email_lower_uq ON users (lower(email));

-- A phone number may become a login identifier later, so it must be unique when present.
CREATE UNIQUE INDEX users_phone_uq ON users (phone) WHERE phone IS NOT NULL;

-- Set for bootstrap/admin-created/admin-reset accounts (temporary credentials). Returned at login.
ALTER TABLE users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;

-- Officers and supervisors always belong to a department.
ALTER TABLE users ADD CONSTRAINT users_staff_dept_ck
    CHECK (role IN ('CITIZEN', 'ADMIN') OR department_id IS NOT NULL);
