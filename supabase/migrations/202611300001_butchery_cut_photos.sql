-- Support custom meat images on butchery_cuts and allow enrolled Butchery stations
-- plus owners/managers to upload and read meat photos in the product-photos bucket.

ALTER TABLE public.butchery_cuts
  ADD COLUMN IF NOT EXISTS photo_path text;

DROP FUNCTION IF EXISTS public.upsert_butchery_cut(uuid, text, text, text, integer, integer, integer, text, boolean, integer);

CREATE OR REPLACE FUNCTION public.upsert_butchery_cut(
  _shop uuid,
  _id text,
  _name text,
  _category text DEFAULT '',
  _price_per_kg_ksh integer DEFAULT 0,
  _buying_price_per_kg_ksh integer DEFAULT 0,
  _stock_grams integer DEFAULT 0,
  _icon_key text DEFAULT 'beef',
  _active boolean DEFAULT true,
  _sort_order integer DEFAULT 0,
  _photo_path text DEFAULT NULL,
  _clear_photo boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
DECLARE
  v_clean_photo text := nullif(btrim(coalesce(_photo_path, '')), '');
BEGIN
  IF auth.uid() IS NULL THEN
    RAISE EXCEPTION 'not_authenticated';
  END IF;
  IF NOT public.can_manage_butchery_catalog(_shop) THEN
    RAISE EXCEPTION 'Only an active owner, manager, or enrolled Butchery station can edit meat items.';
  END IF;

  INSERT INTO public.butchery_cuts (
    id, shop_id, name, category, price_per_kg_ksh, buying_price_per_kg_ksh,
    stock_grams, icon_key, active, sort_order, photo_path, updated_at
  )
  VALUES (
    _id,
    _shop,
    btrim(_name),
    coalesce(btrim(_category), ''),
    greatest(0, least(10000, coalesce(_price_per_kg_ksh, 0))),
    greatest(0, coalesce(_buying_price_per_kg_ksh, 0)),
    greatest(0, coalesce(_stock_grams, 0)),
    coalesce(nullif(btrim(_icon_key), ''), 'beef'),
    coalesce(_active, true),
    coalesce(_sort_order, 0),
    CASE WHEN coalesce(_clear_photo, false) THEN NULL ELSE v_clean_photo END,
    now()
  )
  ON CONFLICT (id) DO UPDATE SET
    name = EXCLUDED.name,
    category = EXCLUDED.category,
    price_per_kg_ksh = EXCLUDED.price_per_kg_ksh,
    buying_price_per_kg_ksh = EXCLUDED.buying_price_per_kg_ksh,
    stock_grams = EXCLUDED.stock_grams,
    icon_key = EXCLUDED.icon_key,
    active = EXCLUDED.active,
    sort_order = EXCLUDED.sort_order,
    photo_path = CASE
      WHEN coalesce(_clear_photo, false) THEN NULL
      WHEN v_clean_photo IS NOT NULL THEN v_clean_photo
      ELSE butchery_cuts.photo_path
    END,
    updated_at = now()
  WHERE butchery_cuts.shop_id = _shop;

  RETURN jsonb_build_object('success', true, 'id', _id, 'photo_path', CASE WHEN coalesce(_clear_photo, false) THEN NULL ELSE v_clean_photo END);
END $$;

REVOKE ALL ON FUNCTION public.upsert_butchery_cut(uuid, text, text, text, integer, integer, integer, text, boolean, integer, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.upsert_butchery_cut(uuid, text, text, text, integer, integer, integer, text, boolean, integer, text, boolean) TO authenticated;

INSERT INTO storage.buckets (id, name, public)
VALUES ('product-photos', 'product-photos', false)
ON CONFLICT (id) DO NOTHING;

DROP POLICY IF EXISTS butchery_cut_photos_member_select ON storage.objects;
CREATE POLICY butchery_cut_photos_member_select ON storage.objects
  FOR SELECT TO authenticated
  USING (
    bucket_id = 'product-photos'
    AND (
      public.is_platform_admin()
      OR EXISTS (
        SELECT 1 FROM public.shop_members m
        WHERE m.user_id = auth.uid()
          AND coalesce(m.employment_status, 'active') = 'active'
          AND m.shop_id::text = (storage.foldername(name))[1]
      )
    )
  );

DROP POLICY IF EXISTS butchery_cut_photos_member_insert ON storage.objects;
CREATE POLICY butchery_cut_photos_member_insert ON storage.objects
  FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'product-photos'
    AND (
      public.is_platform_admin()
      OR EXISTS (
        SELECT 1 FROM public.shop_members m
        WHERE m.user_id = auth.uid()
          AND coalesce(m.employment_status, 'active') = 'active'
          AND m.role IN ('owner', 'manager', 'butchery')
          AND m.shop_id::text = (storage.foldername(name))[1]
      )
    )
  );

DROP POLICY IF EXISTS butchery_cut_photos_member_update ON storage.objects;
CREATE POLICY butchery_cut_photos_member_update ON storage.objects
  FOR UPDATE TO authenticated
  USING (
    bucket_id = 'product-photos'
    AND (
      public.is_platform_admin()
      OR EXISTS (
        SELECT 1 FROM public.shop_members m
        WHERE m.user_id = auth.uid()
          AND coalesce(m.employment_status, 'active') = 'active'
          AND m.role IN ('owner', 'manager', 'butchery')
          AND m.shop_id::text = (storage.foldername(name))[1]
      )
    )
  );

NOTIFY pgrst, 'reload schema';
