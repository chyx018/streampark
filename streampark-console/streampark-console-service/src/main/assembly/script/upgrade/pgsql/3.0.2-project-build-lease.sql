/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

CREATE TABLE IF NOT EXISTS t_project_build_lease (
    project_id BIGINT NOT NULL PRIMARY KEY,
    owner_id VARCHAR(80) NOT NULL,
    heartbeat TIMESTAMP WITH TIME ZONE NOT NULL
);
INSERT INTO t_project_build_lease (project_id, owner_id, heartbeat)
SELECT -1, 'admission', CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM t_project_build_lease WHERE project_id = -1);

-- Drain all builds before migrating. A legacy timestamp has no reliable source zone.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=current_schema()
               AND table_name='t_project_build_lease' AND column_name='heartbeat'
               AND data_type='timestamp without time zone') THEN
        LOCK TABLE t_project_build_lease IN ACCESS EXCLUSIVE MODE;
        IF EXISTS (SELECT 1 FROM t_project_build_lease WHERE project_id <> -1) THEN
            RAISE EXCEPTION 'Drain active project builds before upgrading lease timestamps';
        END IF;
        ALTER TABLE t_project_build_lease ALTER COLUMN heartbeat TYPE TIMESTAMPTZ
            USING heartbeat AT TIME ZONE 'UTC';
        UPDATE t_project_build_lease SET heartbeat=CURRENT_TIMESTAMP WHERE project_id=-1;
    END IF;
END $$;
