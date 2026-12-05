-- Red-flag checklist answers ticked at booking (NULL = none). Values: RedFlag enum names.
ALTER TABLE appointments ADD COLUMN red_flags VARCHAR(200);