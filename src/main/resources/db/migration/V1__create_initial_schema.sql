-- Users of the application.
CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY,
    name          VARCHAR(100)             NOT NULL,
    email         VARCHAR(255)             NOT NULL,
    password_hash VARCHAR(255)             NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),

    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email)
);

-- Income and expense categories, owned by a user.
CREATE TABLE categories (
    id      BIGINT GENERATED ALWAYS AS IDENTITY,
    name    VARCHAR(50) NOT NULL,
    type    VARCHAR(10) NOT NULL,
    user_id BIGINT      NOT NULL,

    CONSTRAINT pk_categories PRIMARY KEY (id),
    CONSTRAINT ck_categories_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT fk_categories_user_id FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uq_categories_user_id_name_type UNIQUE (user_id, name, type)
);

-- Income and expense entries, owned by a user and classified by a category.
CREATE TABLE transactions (
    id          BIGINT GENERATED ALWAYS AS IDENTITY,
    description VARCHAR(255)             NOT NULL,
    amount      NUMERIC(12, 2)           NOT NULL,
    type        VARCHAR(10)              NOT NULL,
    date        DATE                     NOT NULL,
    category_id BIGINT                   NOT NULL,
    user_id     BIGINT                   NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),

    CONSTRAINT pk_transactions PRIMARY KEY (id),
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transactions_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT fk_transactions_category_id FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT,
    CONSTRAINT fk_transactions_user_id FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT
);

-- Indexes for the most common queries on transactions.
-- Primary keys and unique constraints already create their own indexes.
CREATE INDEX idx_transactions_user_id_date ON transactions (user_id, date);
CREATE INDEX idx_transactions_category_id ON transactions (category_id);
