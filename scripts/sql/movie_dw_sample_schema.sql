--
-- PostgreSQL database dump
--



SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: entity; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.entity (
    entity_id text NOT NULL,
    tconst text,
    size integer NOT NULL,
    method text NOT NULL,
    confidence text NOT NULL,
    representative_asin text NOT NULL,
    display_title text NOT NULL,
    year integer,
    year_conflict integer NOT NULL,
    runtime_minutes double precision,
    imdb_title_type text,
    genre_count integer NOT NULL,
    person_count integer NOT NULL,
    has_imdb_credit integer NOT NULL
);


--
-- Name: entity_genre; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.entity_genre (
    entity_id text NOT NULL,
    genre_id text NOT NULL,
    source text NOT NULL
);


--
-- Name: entity_person; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.entity_person (
    entity_id text NOT NULL,
    person_id text NOT NULL,
    role text NOT NULL,
    sources text NOT NULL,
    confidence text NOT NULL,
    link_method text NOT NULL,
    page_link_method text,
    via_asin text,
    ordering text,
    "character" text
);


--
-- Name: entity_product; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.entity_product (
    asin text NOT NULL,
    entity_id text NOT NULL
);


--
-- Name: entity_review_score; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.entity_review_score (
    entity_id text NOT NULL,
    review_count bigint NOT NULL,
    avg_rating_raw numeric
);


--
-- Name: genre_dim; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.genre_dim (
    genre_id text NOT NULL,
    code text NOT NULL,
    name_en text NOT NULL,
    name_zh text NOT NULL,
    parent_id text,
    definition text NOT NULL,
    scope_note text NOT NULL,
    status text NOT NULL
);


--
-- Name: genre_entity_count; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.genre_entity_count (
    genre_id text NOT NULL,
    imdb_entity_count bigint NOT NULL,
    covered_entity_count bigint NOT NULL
);


--
-- Name: movie_review_year; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.movie_review_year (
    year integer NOT NULL,
    review_count bigint NOT NULL,
    rated_count bigint NOT NULL,
    rating_sum numeric
);


--
-- Name: mv_person_pair; Type: MATERIALIZED VIEW; Schema: public; Owner: -
--

CREATE MATERIALIZED VIEW public.mv_person_pair AS
 WITH actors AS (
         SELECT entity_person.entity_id,
            (entity_person.person_id COLLATE "C") AS person_id,
            (entity_person.sources = ANY (ARRAY['imdb'::text, 'imdb,page'::text])) AS imdb_supported
           FROM public.entity_person
          WHERE (entity_person.role = 'actor'::text)
        )
 SELECT a.person_id AS person1_id,
    b.person_id AS person2_id,
    count(*) AS collaboration_count,
    count(*) FILTER (WHERE (a.imdb_supported AND b.imdb_supported)) AS imdb_collaboration_count
   FROM (actors a
     JOIN actors b ON (((a.entity_id = b.entity_id) AND (a.person_id < b.person_id))))
  GROUP BY a.person_id, b.person_id
  WITH NO DATA;


--
-- Name: person; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.person (
    person_id text NOT NULL,
    name text NOT NULL,
    name_key text NOT NULL,
    source text NOT NULL,
    name_form text NOT NULL,
    imdb_name_match integer NOT NULL
);


--
-- Name: person_alias; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.person_alias (
    person_id text NOT NULL,
    raw_name text NOT NULL,
    name_key text NOT NULL,
    source text NOT NULL,
    name_form text NOT NULL
);


--
-- Name: product; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.product (
    asin text NOT NULL,
    title text NOT NULL,
    page_status text NOT NULL,
    v8_class text NOT NULL,
    v8_confidence text,
    category_l1 text,
    category_path text,
    media_format text,
    runtime_minutes double precision,
    tconst text,
    imdb_match_status text NOT NULL,
    director_count integer NOT NULL,
    actor_count integer NOT NULL,
    genre_count integer NOT NULL
);


--
-- Name: product_genre; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.product_genre (
    asin text NOT NULL,
    genre_id text NOT NULL,
    source text NOT NULL
);


--
-- Name: review; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.review (
    review_id bigint NOT NULL,
    asin text NOT NULL,
    reviewer_id text NOT NULL,
    profile_name text,
    rating double precision,
    review_date text,
    summary text NOT NULL,
    body text NOT NULL,
    helpful_yes integer,
    helpful_total integer,
    duplicate_count integer NOT NULL
);


--
-- Name: entity_genre entity_genre_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_genre
    ADD CONSTRAINT entity_genre_pkey PRIMARY KEY (entity_id, genre_id, source);


--
-- Name: entity_person entity_person_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_person
    ADD CONSTRAINT entity_person_pkey PRIMARY KEY (entity_id, person_id, role);


--
-- Name: entity entity_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity
    ADD CONSTRAINT entity_pkey PRIMARY KEY (entity_id);


--
-- Name: entity_product entity_product_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_product
    ADD CONSTRAINT entity_product_pkey PRIMARY KEY (asin);


--
-- Name: entity_review_score entity_review_score_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_review_score
    ADD CONSTRAINT entity_review_score_pkey PRIMARY KEY (entity_id);


--
-- Name: genre_dim genre_dim_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.genre_dim
    ADD CONSTRAINT genre_dim_pkey PRIMARY KEY (genre_id);


--
-- Name: genre_entity_count genre_entity_count_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.genre_entity_count
    ADD CONSTRAINT genre_entity_count_pkey PRIMARY KEY (genre_id);


--
-- Name: movie_review_year movie_review_year_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.movie_review_year
    ADD CONSTRAINT movie_review_year_pkey PRIMARY KEY (year);


--
-- Name: person_alias person_alias_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.person_alias
    ADD CONSTRAINT person_alias_pkey PRIMARY KEY (person_id, raw_name);


--
-- Name: person person_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.person
    ADD CONSTRAINT person_pkey PRIMARY KEY (person_id);


--
-- Name: product_genre product_genre_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.product_genre
    ADD CONSTRAINT product_genre_pkey PRIMARY KEY (asin, genre_id, source);


--
-- Name: product product_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.product
    ADD CONSTRAINT product_pkey PRIMARY KEY (asin);


--
-- Name: review review_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.review
    ADD CONSTRAINT review_pkey PRIMARY KEY (review_id);


--
-- Name: entity_review_score_rank; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX entity_review_score_rank ON public.entity_review_score USING btree (avg_rating_raw DESC, review_count DESC, entity_id COLLATE "C") WHERE (avg_rating_raw IS NOT NULL);


--
-- Name: mv_person_pair_coverage_rank; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX mv_person_pair_coverage_rank ON public.mv_person_pair USING btree (collaboration_count DESC, person1_id, person2_id);


--
-- Name: mv_person_pair_imdb_rank; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX mv_person_pair_imdb_rank ON public.mv_person_pair USING btree (imdb_collaboration_count DESC, person1_id, person2_id) WHERE (imdb_collaboration_count > 0);


--
-- Name: entity_genre entity_genre_entity_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_genre
    ADD CONSTRAINT entity_genre_entity_id_fkey FOREIGN KEY (entity_id) REFERENCES public.entity(entity_id);


--
-- Name: entity_genre entity_genre_genre_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_genre
    ADD CONSTRAINT entity_genre_genre_id_fkey FOREIGN KEY (genre_id) REFERENCES public.genre_dim(genre_id);


--
-- Name: entity_person entity_person_entity_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_person
    ADD CONSTRAINT entity_person_entity_id_fkey FOREIGN KEY (entity_id) REFERENCES public.entity(entity_id);


--
-- Name: entity_person entity_person_person_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_person
    ADD CONSTRAINT entity_person_person_id_fkey FOREIGN KEY (person_id) REFERENCES public.person(person_id);


--
-- Name: entity_product entity_product_asin_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_product
    ADD CONSTRAINT entity_product_asin_fkey FOREIGN KEY (asin) REFERENCES public.product(asin);


--
-- Name: entity_product entity_product_entity_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity_product
    ADD CONSTRAINT entity_product_entity_id_fkey FOREIGN KEY (entity_id) REFERENCES public.entity(entity_id);


--
-- Name: entity entity_representative_asin_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.entity
    ADD CONSTRAINT entity_representative_asin_fkey FOREIGN KEY (representative_asin) REFERENCES public.product(asin);


--
-- Name: person_alias person_alias_person_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.person_alias
    ADD CONSTRAINT person_alias_person_id_fkey FOREIGN KEY (person_id) REFERENCES public.person(person_id);


--
-- Name: product_genre product_genre_asin_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.product_genre
    ADD CONSTRAINT product_genre_asin_fkey FOREIGN KEY (asin) REFERENCES public.product(asin);


--
-- Name: product_genre product_genre_genre_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.product_genre
    ADD CONSTRAINT product_genre_genre_id_fkey FOREIGN KEY (genre_id) REFERENCES public.genre_dim(genre_id);


--
-- Name: review review_asin_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.review
    ADD CONSTRAINT review_asin_fkey FOREIGN KEY (asin) REFERENCES public.product(asin);


--
-- PostgreSQL database dump complete
--


