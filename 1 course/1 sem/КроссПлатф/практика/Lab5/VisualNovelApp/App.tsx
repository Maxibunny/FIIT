import React, { useState } from 'react';
import {
  View,
  Text,
  ImageBackground,
  StyleSheet,
  Dimensions,
  TouchableOpacity,
  Image,
  SafeAreaView,
} from 'react-native';
import { NavigationContainer } from '@react-navigation/native';
import { createNativeStackNavigator } from '@react-navigation/native-stack';

const { width, height } = Dimensions.get('window');

type RootStackParamList = {
  Menu: undefined;
  Game: undefined;
};

const Stack = createNativeStackNavigator<RootStackParamList>();

// Экран главного меню
function MenuScreen({ navigation }: any) {
  return (
    <ImageBackground
      source={require('./assets/images/backgrounds/background1.jpg')}
      style={styles.background}
      resizeMode="cover"
    >
      <SafeAreaView style={styles.container}>
        <View style={styles.menuContainer}>
          <Text style={styles.title}>Гардения</Text>
          <TouchableOpacity
            style={styles.button}
            onPress={() => navigation.navigate('Game')}
          >
            <Text style={styles.buttonText}>Начать игру</Text>
          </TouchableOpacity>
          <TouchableOpacity style={styles.button} onPress={() => {}}>
            <Text style={styles.buttonText}>Выход</Text>
          </TouchableOpacity>
        </View>
      </SafeAreaView>
    </ImageBackground>
  );
}

// Основной игровой экран
function GameScreen({ navigation }: any) {
  const [scene, setScene] = useState(1);
  const [dialog, setDialog] = useState('Привет! Я, Мику. Добро пожаловать в ботанический сад!!!');
  const [character, setCharacter] = useState('char_1.jpg');

  const characterImages: { [key: string]: any } = {
    'char_1.jpg': require('./assets/images/characters/char_1.png'),
    'char_2.png': require('./assets/images/characters/char_2.png'),
    'char_3.png': require('./assets/images/characters/char_3.png'),
  };

  const nextScene = (choice?: number) => {
    if (scene === 1) {
      setDialog('Прогуляемся?');
      setScene(2);
    } else if (scene === 2) {
      if (choice === 1) { // Да
        setCharacter('char_2.png');
        setDialog('Ура!!!');
        // setScene(3);
        setScene(5); // переходим в scene 5
      } else { // Нет
        setCharacter('char_3.png');
        setDialog('Что?');
        setScene(4);
      }
    } else if (scene === 3) {
      setDialog('Отличный выбор! Давай прогуляемся. Конец хорошей ветки :)');
      setScene(5);
    } else if (scene === 4) {
      setDialog('Ладно, иди отсюда. Конец обычной ветки :(');
      setScene(5);
    }
  };

  return (
    <ImageBackground
      source={require('./assets/images/backgrounds/background1.jpg')}
      style={styles.background}
      resizeMode="cover"
    >
      <SafeAreaView style={styles.container}>
        {/* Персонаж — ИСПРАВЛЕННЫЙ БЛОК */}
        <Image
          source={characterImages[character]}
          style={styles.characterCenter}
          resizeMode="contain"
        />

        {/* Блок диалога */}
        <View style={styles.dialogBox}>
          <Text style={styles.dialogText}>{dialog}</Text>
        </View>

        {/* Кнопки */}
        <View style={styles.buttonsContainer}>
          {scene === 1 && (
            <TouchableOpacity style={styles.choiceButton} onPress={() => nextScene()}>
              <Text style={styles.choiceText}>Продолжить</Text>
            </TouchableOpacity>
          )}
          {scene === 2 && (
            <>
              <TouchableOpacity style={styles.choiceButton} onPress={() => nextScene(1)}>
                <Text style={styles.choiceText}>Да</Text>
              </TouchableOpacity>
              <TouchableOpacity style={styles.choiceButton} onPress={() => nextScene(2)}>
                <Text style={styles.choiceText}>Нет</Text>
              </TouchableOpacity>
            </>
          )}
          {scene === 4 && (
            <View style={[styles.buttonsContainer, { marginTop: 20, gap: 15 }]}>
              <TouchableOpacity
                style={styles.choiceButton}
                onPress={() => {
                  setScene(1);
                  setDialog('Привет! Я, Мику. Добро пожаловать в ботанический сад!!!');
                  setCharacter('char_1.jpg');
                }}
              >
                <Text style={styles.choiceText}>Начать заново</Text>
              </TouchableOpacity>

              <TouchableOpacity
                style={styles.choiceButton}
                onPress={() => navigation.navigate('Menu')}
              >
                <Text style={styles.choiceText}>Выход в меню</Text>
              </TouchableOpacity>
            </View>
          )}
          {scene === 5 && (
            <View style={[styles.buttonsContainer, { marginTop: 20, gap: 15 }]}>
              <TouchableOpacity
                style={styles.choiceButton}
                onPress={() => {
                  setScene(1);
                  setDialog('Привет! Я, Мику. Добро пожаловать в ботанический сад!!!');
                  setCharacter('char_1.jpg');
                }}
              >
                <Text style={styles.choiceText}>Начать заново</Text>
              </TouchableOpacity>

              <TouchableOpacity
                style={styles.choiceButton}
                onPress={() => navigation.navigate('Menu')}
              >
                <Text style={styles.choiceText}>Выход в меню</Text>
              </TouchableOpacity>
            </View>
          )}
        </View>
      </SafeAreaView>
    </ImageBackground>
  );
}

// Стили
const styles = StyleSheet.create({
  background: {
    width: '100%',
    height: '100%',
  },
  container: {
    flex: 1,
    justifyContent: 'flex-end',
  },
  menuContainer: {
    alignItems: 'center',
    marginBottom: 100,
  },
  title: {
    fontSize: 40,
    color: 'white',
    fontWeight: 'bold',
    textShadowColor: 'black',
    textShadowRadius: 10,
    marginBottom: 50,
  },
  button: {
    backgroundColor: 'rgba(0,0,0,0.6)',
    padding: 15,
    borderRadius: 10,
    margin: 10,
    width: 200,
  },
  buttonText: {
    color: 'white',
    fontSize: 24,
    textAlign: 'center',
  },
  characterLeft: {
    position: 'absolute',
    bottom: 150,
    left: 20,
    height: height * 0.7,
    width: width * 0.5,
  },
  characterRight: {
    position: 'absolute',
    bottom: 150,
    right: 20,
    height: height * 0.7,
    width: width * 0.5,
  },
  dialogBox: {
    backgroundColor: 'rgba(0,0,0,0.7)',
    padding: 20,
    margin: 20,
    borderRadius: 15,
    minHeight: 150,
  },
  dialogText: {
    color: 'white',
    fontSize: 22,
    lineHeight: 30,
  },
  buttonsContainer: {
    alignItems: 'center',
    marginBottom: 30,
  },
  finalButtonsContainer: {
    alignItems: 'center',
    marginTop: 20,
    gap: 15, // вертикальный отступ между кнопками
  },
  choiceButton: {
    backgroundColor: 'rgba(0,100,200,0.8)',
    padding: 15,
    borderRadius: 10,
    margin: 10,
    width: 300,
  },
  choiceText: {
    color: 'white',
    fontSize: 20,
    textAlign: 'center',
    fontWeight: 'bold',
  },
  characterCenter: {
    position: 'absolute',
    bottom: 150,
    alignSelf: 'center',
    height: height * 0.7,
    width: width * 0.8,
  },
});

export default function App() {
  return (
    <NavigationContainer>
      <Stack.Navigator initialRouteName="Menu" screenOptions={{ headerShown: false }}>
        <Stack.Screen name="Menu" component={MenuScreen} />
        <Stack.Screen name="Game" component={GameScreen} />
      </Stack.Navigator>
    </NavigationContainer>
  );
}