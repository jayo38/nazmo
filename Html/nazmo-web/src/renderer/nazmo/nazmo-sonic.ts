// AudioMuse (parecido por sonido) va primero en radios, mixes y cola inteligente, como en la app.
// Se puede apagar en Ajustes › Radio y mixes; se guarda en el navegador.
const KEY = 'nazmo_audiomuse';

export const usesSonic = () => localStorage.getItem(KEY) !== '0';
export const setUsesSonic = (on: boolean) => localStorage.setItem(KEY, on ? '1' : '0');
