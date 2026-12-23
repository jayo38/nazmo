import styles from './nazmo-brand.module.css';
import NazmoLogo from './nazmo-logo.png';

export const NazmoBrand = () => (
    <div className={styles.brand}>
        <img alt="" height="32" src={NazmoLogo} width="32" />
        <span>Nazmo</span>
    </div>
);
