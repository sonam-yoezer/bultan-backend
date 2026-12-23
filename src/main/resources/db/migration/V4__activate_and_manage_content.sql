-- Target database: PostgreSQL.
-- Content items can now be switched off (active = false) or deleted, and lists can grow.

-- Services are an ordered, open-ended list now.
ALTER TABLE site_content ADD COLUMN sort_order INT NOT NULL DEFAULT 0;
UPDATE site_content SET sort_order = CASE content_key
    WHEN 'service:carpentry'   THEN 1
    WHEN 'service:roofing'     THEN 2
    WHEN 'service:painting'    THEN 3
    WHEN 'service:bathroom'    THEN 4
    WHEN 'service:paving'      THEN 5
    WHEN 'service:maintenance' THEN 6
    ELSE 0 END
WHERE content_key LIKE 'service:%';

-- Projects can be hidden from the website without deleting them.
ALTER TABLE project ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

-- Home "values": plain strings become { text, active } objects, order kept.
UPDATE site_content
SET data = jsonb_set(data, '{values}', COALESCE((
        SELECT jsonb_agg(jsonb_build_object('text', v.t, 'active', TRUE) ORDER BY v.n)
        FROM jsonb_array_elements_text(data -> 'values') WITH ORDINALITY AS v(t, n)
    ), '[]'::jsonb))
WHERE content_key = 'home' AND jsonb_typeof(data -> 'values') = 'array';

-- About "values": each gets active = true, order kept.
UPDATE site_content
SET data = jsonb_set(data, '{values}', COALESCE((
        SELECT jsonb_agg(v.e || '{"active": true}'::jsonb ORDER BY v.n)
        FROM jsonb_array_elements(data -> 'values') WITH ORDINALITY AS v(e, n)
    ), '[]'::jsonb))
WHERE content_key = 'about' AND jsonb_typeof(data -> 'values') = 'array';

-- Services and the enquiry band get an active flag.
UPDATE site_content SET data = data || '{"active": true}'::jsonb
WHERE content_key LIKE 'service:%' OR content_key = 'enquiry-band';
