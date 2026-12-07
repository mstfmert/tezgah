-- Reserved listings stay in the feed with a badge, so the feed's partial indexes cover them too.
DROP INDEX listings_newest;
DROP INDEX listings_price;
DROP INDEX listings_category;
DROP INDEX listings_city;

CREATE INDEX listings_newest   ON listings (created_at DESC, id DESC) WHERE status IN ('ACTIVE', 'RESERVED') AND deleted_at IS NULL;
CREATE INDEX listings_price    ON listings (price_kurus, id)          WHERE status IN ('ACTIVE', 'RESERVED') AND deleted_at IS NULL;
CREATE INDEX listings_category ON listings (category_id, created_at DESC, id DESC) WHERE status IN ('ACTIVE', 'RESERVED') AND deleted_at IS NULL;
CREATE INDEX listings_city     ON listings (city_key, created_at DESC, id DESC)    WHERE status IN ('ACTIVE', 'RESERVED') AND deleted_at IS NULL;
