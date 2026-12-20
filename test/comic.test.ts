import { after, before, test } from "node:test";
import assert from "node:assert/strict";
import type { FastifyInstance } from "fastify";
import { createTestPlayer, createTestServer, decodeGameBody, encodeGameBody, gameHeaders } from "./helpers";

let fastify: FastifyInstance;
let cleanup: () => Promise<void>;

before(async () => {
    ({ fastify, cleanup } = await createTestServer());
});

after(async () => {
    await cleanup();
});

test("comic/get_list returns paginated Flipper World comics (kind=0)", async () => {
    const player = await createTestPlayer(fastify);
    const response = await fastify.inject({
        method: "POST",
        url: "/latest/api/index.php/comic/get_list",
        headers: gameHeaders(player.udid),
        payload: encodeGameBody({ api_count: 1, viewer_id: player.viewerId, kind: 0, page_index: 0 }),
    });
    assert.equal(response.statusCode, 200);
    const data = decodeGameBody(response.body).data;
    assert.equal(data.total_count, 401);
    assert.equal(data.current_page_index, 0);
    assert.equal(data.comic_list.length, 9);
    assert.equal(data.comic_list[0].episode, 401);
    assert.match(data.comic_list[0].media_image.main, /\/comics-en\/401\/base\.png$/);
});

test("comic/get_list returns Stella's W.F. 101 guides (kind=1)", async () => {
    const player = await createTestPlayer(fastify);
    const response = await fastify.inject({
        method: "POST",
        url: "/latest/api/index.php/comic/get_list",
        headers: gameHeaders(player.udid),
        payload: encodeGameBody({ api_count: 2, viewer_id: player.viewerId, kind: 1, page_index: 1 }),
    });
    assert.equal(response.statusCode, 200);
    const data = decodeGameBody(response.body).data;
    assert.equal(data.total_count, 13);
    assert.equal(data.current_page_index, 1);
    assert.equal(data.comic_list.length, 4);
    assert.match(data.comic_list[0].media_image.thumbnail_s, /\/stella-en\/\d+\/small\.png$/);
});

test("comic/get_list honors COMICS_CDN_URL override", async () => {
    const prev = process.env.COMICS_CDN_URL;
    process.env.COMICS_CDN_URL = "https://cdn.example.test/comics/";
    try {
        const player = await createTestPlayer(fastify);
        const response = await fastify.inject({
            method: "POST",
            url: "/latest/api/index.php/comic/get_list",
            headers: gameHeaders(player.udid),
            payload: encodeGameBody({ api_count: 3, viewer_id: player.viewerId, kind: 1, page_index: 0 }),
        });
        assert.equal(response.statusCode, 200);
        const data = decodeGameBody(response.body).data;
        assert.equal(data.comic_list[0].media_image.main, "https://cdn.example.test/comics/stella-en/13/base.png");
    } finally {
        if (prev === undefined) delete process.env.COMICS_CDN_URL;
        else process.env.COMICS_CDN_URL = prev;
    }
});
