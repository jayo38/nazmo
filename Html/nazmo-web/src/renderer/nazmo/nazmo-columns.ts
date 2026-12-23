import type { ItemTableListColumnConfig } from '/@/renderer/components/item-list/types';

import { TableColumn } from '/@/shared/types/types';

const TITLES = new Set<string>([
    TableColumn.TITLE,
    TableColumn.TITLE_ARTIST,
    TableColumn.TITLE_COMBINED,
]);
const KEEP = new Set<string>([
    ...TITLES,
    TableColumn.IMAGE,
    TableColumn.PLAYLIST_REORDER,
    TableColumn.TRACK_NUMBER,
    TableColumn.USER_FAVORITE,
]);

/** En el móvil solo caben carátula, título y corazón; el título ocupa todo lo que sobra. */
export const mobileColumns = (columns: ItemTableListColumnConfig[]) => {
    if (!columns.some((column) => TITLES.has(column.id) && column.isEnabled !== false)) {
        return columns;
    }
    return columns
        .filter((column) => KEEP.has(column.id))
        .map((column) => (TITLES.has(column.id) ? { ...column, autoSize: true } : column));
};
