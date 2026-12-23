import styles from './left-sidebar.module.css';

import { NazmoRail } from '/@/renderer/nazmo/nazmo-nav';

export const LeftSidebar = () => (
    <aside className={styles.container} id="sidebar">
        <NazmoRail />
    </aside>
);
