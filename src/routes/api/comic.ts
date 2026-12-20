// comic/get_list: the Menu's 4-panel comics (Flipper World, kind=0) and Stella's W.F. 101 guides (kind=1).
// Serves episode metadata and image URLs from COMICS_CDN_URL (default: WF JukeBox CDN).

import { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import { generateDataHeaders } from "../../utils";
import { gameBody, integer } from "../schemas";
import comicsEnData from "../../../assets/comics.json";

interface ComicAssetEntry {
    episode: number;
    title: string;
    commenceTime: string;
}

interface GetListBody {
    api_count?: number;
    viewer_id: number;
    kind?: number;
    page_index?: number;
}

const DEFAULT_CDN_BASE = "https://wfjukebox.b-cdn.net/comics";
const PAGE_SIZE = 9;
const STELLA_TITLES = [
    "Basic Guide to Dashing",
    "Intermediate Guide to Dashing",
    "Skill Gauges",
    "How to Build Skill Chains",
    "Guarding",
    "Aiming for Soft Spots",
    "The Mana Board",
    "Leveling Up",
    "Power Flips",
    "Elements",
    "Awakening Armaments",
    "Ability Cores",
    "Seconds",
];

const mainComics = (comicsEnData as ComicAssetEntry[])
    .slice()
    .sort((a, b) => b.episode - a.episode);

const stellaComics: ComicAssetEntry[] = STELLA_TITLES.map((title, i) => ({
    episode: i + 1,
    title,
    commenceTime: "",
})).sort((a, b) => b.episode - a.episode);

const getListSchema = gameBody({
    kind: integer,
    page_index: integer,
});

function comicsCdnBase(): string {
    const raw = (process.env.COMICS_CDN_URL || DEFAULT_CDN_BASE).trim();
    return (raw || DEFAULT_CDN_BASE).replace(/\/+$/, "");
}

const routes = async (fastify: FastifyInstance) => {
    fastify.post("/get_list", { schema: getListSchema }, async (request: FastifyRequest, reply: FastifyReply) => {
        const body = request.body as GetListBody;
        const isStella = Number(body.kind) === 1;
        const folder = isStella ? "stella-en" : "comics-en";
        const list = isStella ? stellaComics : mainComics;

        const rawPage = Number(body.page_index ?? 0);
        const pageIndex = Number.isFinite(rawPage) && rawPage >= 0 ? Math.floor(rawPage) : 0;
        const start = pageIndex * PAGE_SIZE;
        const slice = list.slice(start, start + PAGE_SIZE);
        const cdnBase = comicsCdnBase();

        const comicList = slice.map((c) => ({
            episode: c.episode,
            title: c.title,
            media_image: {
                thumbnail_s: `${cdnBase}/${folder}/${c.episode}/small.png`,
                thumbnail_l: `${cdnBase}/${folder}/${c.episode}/large.png`,
                main: `${cdnBase}/${folder}/${c.episode}/base.png`,
            },
        }));

        reply.header("content-type", "application/x-msgpack");
        return reply.status(200).send({
            data_headers: generateDataHeaders({ viewer_id: request.viewer.viewerId }),
            data: {
                total_count: list.length,
                current_page_index: pageIndex,
                comic_list: comicList,
            },
        });
    });
};

export default routes;
