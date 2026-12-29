/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        cinema: {
          bg: '#0B0F19',
          surface: '#131A2B',
          border: '#232F46',
          accent: '#E11D48',
          accentHover: '#F43F5E',
          gold: '#F59E0B',
        },
      },
    },
  },
  plugins: [],
};
